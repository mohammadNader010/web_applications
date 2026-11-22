# تحدّي Lab 03: Admission Control بسعة 50

تم تطبيق ورقة `session3-lab-challenge.pdf` على المشروع الموجود، مع إعادة استخدام نفس السيرفر وFrame ومعالج الطلبات. وضع `challenge` يحدد 50 تصريحاً، بينما وضع `admission` السابق يبقى بسعة 100 لتجارب المحاضرة الأصلية. التشغيل دون وسيطات يبقى virtual بلا حد قبول، و`ConcurrentKvServer` يبقى fixed pool من 8 خيوط.

## التشغيل أمام المعيد على PowerShell

افتح الطرفيات في جذر المشروع، وتأكد أن `java -version` و`javac -version` يعرضان JDK 21. أوقف أي سيرفر سابق على المنفذ 6000.

ترجمة ملفات اللاب:

```powershell
New-Item -ItemType Directory -Force .\lab02-concurrent-server\build | Out-Null
$sources = @(Get-ChildItem .\lab02-concurrent-server\src\main\java\*.java | ForEach-Object { $_.FullName })
javac --release 21 -encoding UTF-8 -d .\lab02-concurrent-server\build $sources
if ($LASTEXITCODE -ne 0) { throw 'Compilation failed' }
```

**الطرفية 1، تشغيل وضع التحدّي:**

```powershell
java -cp .\lab02-concurrent-server\build VirtualKvServer challenge
```

يجب أن يظهر `mode=virtual admission=50`.

**الطرفية 3، طلب عادي قبل الضغط:**

```powershell
java -cp .\lab02-concurrent-server\build KvClient SET 'name=Ali'
java -cp .\lab02-concurrent-server\build KvClient GET name
```

الخرج `OK` ثم `OK Ali`. بقيت حمولة رد SET فارغة كما في Session 2؛ كلمة `Stored` في مثال الورقة ليست تغييراً ضرورياً للبروتوكول.

**الطرفية 2، ملء المقاعد الخمسين لمدة 120 ثانية:**

```powershell
java -cp .\lab02-concurrent-server\build IdleClients 50 120
```

انتظر `served=50 waiting=0` و`active=50` في السيرفر.

**الطرفية 3، طلب زائد:**

```powershell
java -cp .\lab02-concurrent-server\build KvClient GET name
```

الخرج:

```text
BUSY Server Overloaded - Please Retry
```

نوع Frame في الشبكة هو `0x13`، ورقم الرد هو نفس requestId للطلب. شكل طباعة KvClient بقي بسيطاً ومتوافقاً مع أدواتنا السابقة؛ ليس مطلوباً أن يطابق تنسيق السطر المزخرف في مثال الورقة.

أوقف IdleClients بـCtrl+C، وانتظر `active=0`، ثم أعد GET: يعمل طبيعياً، وهذا يوضح إعادة التصاريح.

**اختبار دفعة 300 محاولة، بعد عودة active إلى صفر:**

```powershell
java -cp .\lab02-concurrent-server\build AdmissionCheck 300 6000 50
```

المعاملات: عدد المحاولات، المنفذ، السعة المتوقعة في الاختبار. المعامل الثالث يغير توقع أداة الاختبار فقط؛ سعة السيرفر يحددها وضع تشغيله.

المتوقع على سيرفر بلا عملاء آخرين:

```text
[ADMISSION] attempts=300 accepted=50 rejected(BUSY)= 250 failed=0
```

الأعداد تُحسب من الردود المستلمة. لا تغلق أداة الاختبار الاتصالات المقبولة حتى تصل ردود الدفعة كلها، حتى لا تتدوّر التصاريح أثناء الاختبار وتخفي سقف التزامن.

## مواضع الكود التي تعرضها

كل ملفات Java التالية داخل `lab02-concurrent-server/src/main/java`:

| المتطلب | الملف والطريقة | التطبيق |
|---|---|---|
| سعة 50 | `VirtualKvServer.main` | وضع challenge يمرر `capacity=50` إلى السيرفر المشترك |
| إنشاء الحارس | constructor في `ConcurrentKvServer` | `new Semaphore(capacity)`؛ في التحدي تساوي capacity العدد 50 |
| Fail-Fast | `ConcurrentKvServer.start` | `tryAcquire()` دون `acquire()`؛ لا انتظار لتوفر تصريح |
| رفض زائد السعة | `ConcurrentKvServer.rejectClient` | مهمة virtual قصيرة تقرأ أول Frame، ثم ترد BUSY وتغلق |
| النص الدقيق | `ConcurrentKvServer.rejectClient` | `Server Overloaded - Please Retry` ونوع الرد `0x13` |
| إعادة التصريح | `finally` داخل مهمة الاتصال في `start` | يعيد تصريح الاتصال المقبول عند انتهاء المعالج؛ ويعاد أيضاً إذا رفض executor تسليم المهمة أثناء الإغلاق |
| عدم تغيير البروتوكول | `Frame` و`processRequest` | نفس تركيب Frame ونفس SET/GET/DEL/STATS والتحقق من الحمولة |
| اختبار الرد | `AdmissionCheck.main` | فحص نوع BUSY وrequestId والنص؛ فصل الرفض عن أخطاء الاتصال |
| إغلاق منظم | `ConcurrentKvServer.shutdown` | وقف accept، فترة سماح، إغلاق sockets المتبقية ومقاطعة المهام |

المقبول يحتفظ بالتصريح طوال عمر الاتصال، وليس لكل طلب. مهام رد BUSY لا تملك تصريحاً ولا تدخل المعالجة العادية؛ لذلك قد يوجد أكثر من 50 socket لفترة وجيزة، لكن عدد الاتصالات المقبولة للمعالجة لا يتجاوز 50.

## قراءة الطلب وتفادي RST

الترتيب في `rejectClient` هو:

```java
Frame request = Frame.readFrom(in);
reply(request, BUSY, "Server Overloaded - Please Retry").writeTo(out);
```

ثم يغلق `try-with-resources` السوكت. لا نغلق مباشرة بعد accept، ولا نستخدم `available()` لتخمين حجم الطلب. `Frame.readFrom` يقرأ Header والحمولة كاملة ويتحقق من الطول.

هذا يطبق نمط الورقة: طلب واحد، ثم BUSY، ثم إغلاق. لا يدّعي تفريغ عدد غير محدود من الطلبات الإضافية إذا أرسل عميل عدة طلبات دفعة واحدة دون انتظار الرد. مهلة قراءة المرفوض 3 ثوانٍ؛ Fail-Fast يعني عدم الانتظار على Semaphore، لكنه لا يلغي انتظار وصول أول طلب من العميل.

## ملاحظتان على خطوات الورقة

- الورقة تحدد 50 تصريحاً ثم تقترح `IdleClients 15`. في برنامجنا كل عميل يمثل اتصالاً واحداً، لذلك 15 لا تملأ 50؛ نستخدم `IdleClients 50 120` ثم اتصالاً إضافياً، أو دفعة 300 محاولة.
- أوامر `src/lab03` في الورقة تخص بنية ملفات مختلفة. الأوامر أعلاه تستخدم البنية الموجودة دون نقل الملفات أو إنشاء نسخة مكررة من السيرفر.

## زمن الرد المطلوب: أقل من 5ms

لا نستطيع ضمان هذا الزمن على كل جهاز أو لكل جدولة JVM. تقرير `SESSION3_CHALLENGE_RESULTS.md` يسجل الحد الأدنى والوسيط والأقصى وعدد العينات الأقل من 5ms فعلياً. القياس يشمل فتح اتصال TCP وإرسال الطلب وقراءة الرد، ولا يشمل تشغيل عملية Java جديدة.

`Measure-Command { java ... }` يضيف زمن بدء JVM، لذلك لا يصلح وحده لقياس زمن BUSY بهذا الحد الصغير. سكربت التحقق يقيس الشبكة مباشرة، ويتأكد أيضاً من وصول EOF بعد BUSY بدلاً من Connection reset. لم نلتقط حزم TCP، فلا ندعي معاينة FIN على مستوى الحزم.

## إعادة الاختبارات

بعد إيقاف السيرفر اليدوي، ومع توفر Python 3 وJDK 21:

```powershell
python .\scripts\verify_session3_challenge.py
```

Python أداة اختبار فقط، وليس تبعية للسيرفر أو عملاء Java. الاختبار يجرب الردود العادية، 300 محاولة بسعة 50، نص BUSY، requestId، الإغلاق بعد الرد، طلباً مجزأً بحمولة 64 KiB، ثم إعادة التصاريح بعد EOF وإطارات خاطئة ومهلة خمول، والإغلاق المنظم. يحتاج نحو نصف دقيقة أو أكثر حسب الجهاز، لأنه ينتظر مهلة الخمول 15 ثانية فعلياً.

نتائج التشغيل على الجهاز الحالي محفوظة في `SESSION3_CHALLENGE_RESULTS.md`. أوامر PowerShell لم تُجرّب في بيئة Windows هنا.

## جوابا المناقشة الشفوية

**ما الفرق بين tryAcquire وacquire؟**

`tryAcquire()` تحجز فوراً أو تعيد false، فنرفض الزيادة بوضوح. `acquire()` تنتظر تصريحاً وتراكم مهام تنتظر السعة، مما يزيد latency؛ لذلك لا نستخدمها هنا.

**لماذا نقرأ قبل BUSY والإغلاق؟**

لأن إغلاق TCP مع بيانات واردة غير مقروءة قد يؤدي إلى RST ويمنع وصول الرد بالشكل المتوقع. نقرأ الطلب كاملاً أولاً، ثم نرسل BUSY بنفس requestId، ثم نغلق. العميل يعرف أن الرفض بسبب الحمل ويستطيع إعادة المحاولة لاحقاً.
