# لابات Session 3: Virtual Threads وHigh-Concurrency Servers

**تحدّي Lab 03 الإضافي:** وضع `VirtualKvServer challenge` يطبق سعة 50 ورد BUSY بالنص المحدد في ورقة التحدي. خطوات العرض والاختبار في [SESSION3_CHALLENGE.md](SESSION3_CHALLENGE.md). وضع `admission` أدناه يبقى بسعة 100 حسب المحاضرة الأصلية.

هذا امتداد للمشروع الموجود، وليس مشروعاً جديداً. كل كود Session 3 موجود في `lab02-concurrent-server/src/main/java`. استُخدم نفس `ConcurrentKvServer` ونفس معالج الطلبات في الوضعين. بقي `Frame.java` و`KvBenchmark.java` كما هما، وبقي اللابان `lab01-sequential-server` و`lab03-live-metrics-challenge` مستقلين.

المرجع: محاضرة `Session03-Virtual-Threads.pdf` التي أرسلتها. طُبقت اللابات الثلاثة وتجربتا CarrierHop وPinning. بقي رد STATS القديم `active:X,total:Y` للمحافظة على Session 2؛ الإحصاءات الإضافية تظهر في الطرفية. استُخدم قفل مستقل لكل SLOW كما في المحاضرة.

## 1. التحضير والبناء على Windows PowerShell

افتح PowerShell داخل مجلد المشروع. تأكد أن **java وjavac كلاهما من JDK 21**:

```powershell
java -version
javac -version
```

إذا كان الإصدار الافتراضي مختلفاً، عدّل المسار التالي حسب مكان JDK 21 عندك، وكرره في كل طرفية:

```powershell
$env:JAVA_HOME = 'C:\Program Files\Java\jdk-21'
$env:Path = "$env:JAVA_HOME\bin;$env:Path"
```

لترجمة كل المشروع دون Maven أو Gradle، من المجلد الرئيسي:

```powershell
$ErrorActionPreference = 'Stop'
foreach ($lab in @('lab01-sequential-server', 'lab02-concurrent-server', 'lab03-live-metrics-challenge')) {
    New-Item -ItemType Directory -Force "$lab\build" | Out-Null
    $sources = @(Get-ChildItem "$lab\src\main\java\*.java" | ForEach-Object { $_.FullName })
    javac --release 21 -encoding UTF-8 -d "$lab\build" $sources
    if ($LASTEXITCODE -ne 0) { throw "Compilation failed: $lab" }
}
```

لا توجد مكتبات خارجية. جميع أوامر اللاب أدناه تعمل من المجلد الرئيسي. افتح **ثلاث طرفيات** في نفس المجلد. لا تشغّل سيرفرين معاً على المنفذ 6000. أوقف السيرفر السابق بـCtrl+C وانتظر `[STOP]` قبل تشغيل التالي. يمكن أن يستغرق الإغلاق عدة ثوانٍ بسبب فترة السماح.

## 2. LAB 01: سقف الـFixed Thread Pool

**الطرفية 1، السيرفر:**

```powershell
java -cp .\lab02-concurrent-server\build ConcurrentKvServer
```

**الطرفية 3، قياس البداية:**

```powershell
java -cp .\lab02-concurrent-server\build KvBenchmark
```

المتوقع عادة نجاح 50/50 دون حمل. ثم **الطرفية 2، افتح 200 اتصال مستمر لمدة 120 ثانية:**

```powershell
java -cp .\lab02-concurrent-server\build IdleClients 200 120
```

انتظر سطر `served=8 waiting=192` ثم أعد أمر `KvBenchmark` في الطرفية 3 أثناء بقاء IdleClients. مثال توضيحي، وليس نتيجة أداء مضمونة:

```text
[IDLE] connected=200 served=8 waiting=192 closed/failed=0
[METRICS] connected=200 active=8 queued=192 platform=15 success=58 failed=0 timeouts=0 accepted=250 rejected=0
Successful Reqs : 0 / 50
Failed / Timeout : 50 / 50
```

كل اتصال يحتجز عاملاً طوال بقائه مفتوحاً. اكتمل TCP لـ200 عميل، لكن 8 فقط دخلوا `handleClient`، والبقية في طابور executor، لا في طابور TCP. طلبات benchmark قد يكتمل إرسالها، لكن لا تجد عاملاً قبل مهلة القراءة البالغة 3 ثوانٍ.

`IdleClients` يرسل GET خفيفاً كل 3 ثوانٍ بعد الرد؛ لذلك لا يفصل السيرفر العملاء الثمانية بعد مهلة الخمول 15 ثانية. العملاء المنتظرون يرسلون طلباً واحداً وينتظرون الرد. العدد `served` يعني اتصالاً تلقى رداً واحداً على الأقل وما زال مفتوحاً؛ انتظر بضعة ثوانٍ لاستقرار أول قراءة. Ctrl+C في طرفية IdleClients يغلق اتصالاته، أو انتظر انتهاء المدة.

يمكن عد اتصالات TCP من PowerShell:

```powershell
@(Get-NetTCPConnection -LocalPort 6000 -State Established -ErrorAction SilentlyContinue).Count
```

السيرفر يطبع الإحصاءات كل ثانية. قد تظهر أسطر `[CONNECT]` إضافية، ثم تستقر الأسطر الدورية.

## 3. LAB 02: Virtual Threads

أوقف IdleClients والسيرفر السابق. **الطرفية 1:**

```powershell
java -cp .\lab02-concurrent-server\build VirtualKvServer
```

**الطرفية 3، قياس البداية:**

```powershell
java -cp .\lab02-concurrent-server\build KvBenchmark
```

**الطرفية 2:**

```powershell
java -cp .\lab02-concurrent-server\build IdleClients 200 120
```

انتظر `served=200 waiting=0` ثم شغّل benchmark في الطرفية 3. أوقف IdleClients فقط، وانتظر نزول `active=0` ثم جرّب:

```powershell
java -cp .\lab02-concurrent-server\build IdleClients 2000 120
```

أعد benchmark في الطرفية 3. مثال:

```text
[IDLE] connected=2000 served=2000 waiting=0 closed/failed=0
[METRICS] connected=2000 active=2000 queued=0 platform=28 success=2000 failed=0 timeouts=0 accepted=2000 rejected=0
Successful Reqs : 50 / 50
Failed / Timeout : 0 / 50
```

التغيير الأساسي في constructor داخل `ConcurrentKvServer`: اختيار `Executors.newVirtualThreadPerTaskExecutor()` بدلاً من `Executors.newFixedThreadPool(8)`. كل اتصال له virtual thread، ونفس `Frame.readFrom` ونفس المعالجة. حين ينتظر الخيط بيانات الشبكة يُركن عادة وتتحرر الـcarrier لخيط آخر. العدد `active` هنا يشمل الاتصالات التي تنتظر القراءة، وليس عدد الأنوية المشغولة.

سجّل مقارنة بسيطة:

| الوضع | الاتصالات | active | queued | نجاح benchmark |
|---|---:|---:|---:|---|
| fixed | 200 | 8 | 192 قبل benchmark | غالباً 0/50 تحت هذا الحمل |
| virtual | 200 | 200 | 0 | غالباً 50/50 |
| virtual | 2000 | 2000 | 0 | غالباً 50/50 إذا سمحت الموارد |

قارن `platform` في جهازك أيضاً. ليس مطلوباً أن يساوي 28 أو أن يبقى ثابتاً تماماً؛ يشمل خيوط JVM والمنسق والطباعة، ولا يشمل virtual threads. يبقى حد الملفات المفتوحة والذاكرة والمنافذ المؤقتة قائماً. إذا ظهر `closed/failed` أو خطأ موارد عند 2000، سجّل العدد الفعلي والخطأ ولا تعتبره نجاحاً كاملاً.

### B. Carrier Hop

يمكن إيقاف السيرفر والعمل في طرفية واحدة:

```powershell
java -cp .\lab02-concurrent-server\build CarrierHop
```

مثال توضيحي:

```text
VirtualThread[#28]/runnable@ForkJoinPool-1-worker-1
VirtualThread[#28]/runnable@ForkJoinPool-1-worker-7
```

رقم virtual thread بقي `28`، بينما carrier تغيّرت من worker-1 إلى worker-7 بعد `sleep`. تنشئ التجربة 8 خيوط افتراضية، وكل منها يطبع خمس مرات. الانتقال **ممكن وليس مضموناً** في كل تشغيل؛ أعد التجربة إذا لم يظهر انتقال. الـcarrier هي platform thread تنفذ virtual thread في تلك اللحظة.

### C. Pinning على Java 21

أوقف كل العملاء والسيرفرات السابقة. نحدّ عدد carriers إلى اثنتين حتى يكون العرض صغيراً وواضحاً، مهما كان عدد أنوية الجهاز. **الطرفية 1، الوضع الذي يسبب pinning:**

```powershell
java '-Djdk.virtualThreadScheduler.parallelism=2' '-Djdk.virtualThreadScheduler.maxPoolSize=2' '-Djdk.tracePinnedThreads=short' -cp .\lab02-concurrent-server\build VirtualKvServer sync
```

**الطرفية 2:**

```powershell
java -cp .\lab02-concurrent-server\build PinningCheck 4
```

ترسل الأداة أربعة SLOW متزامنة، وتنتظر 300ms ثم تقيس GET عادياً. كل SLOW ينام 2000ms داخل `synchronized`. على Java 21 قد يحتجز الـcarrier وتنتظر GET توفر واحدة. يظهر أيضاً trace يذكر `slowRequest` في السيرفر.

أوقف السيرفر بـCtrl+C. **الطرفية 1، الحل:**

```powershell
java '-Djdk.virtualThreadScheduler.parallelism=2' '-Djdk.virtualThreadScheduler.maxPoolSize=2' '-Djdk.tracePinnedThreads=short' -cp .\lab02-concurrent-server\build VirtualKvServer lock
```

ثم أعد `PinningCheck 4` في الطرفية 2. مثال توضيحي:

```text
# sync
GET latency while SLOW calls run : 3700.0 ms
All 4 SLOW calls finished in : 4100.0 ms
# lock
GET latency while SLOW calls run : 5.0 ms
All 4 SLOW calls finished in : 2100.0 ms
```

الأرقام تعتمد على الجدولة والجهاز. المهم انخفاض انتظار GET، لا اختفاء نوم SLOW. `ReentrantLock` مع `try/finally` يسمح للخيط بالـunmount أثناء النوم. القفل مستقل لكل طلب في الوضعين كما في المحاضرة؛ لا توجد حاجة مشتركة تجعل طلبات SLOW تنتظر بعضها. هذه تجربة تعليمية لقياس pinning. Java 24 وما بعده أصلحت حالة pinning هذه؛ استخدم **21** كي ترى الفرق المطلوب.

أمر SLOW اليدوي، مع السيرفر المناسب:

```powershell
java -cp .\lab02-concurrent-server\build KvClient SLOW
```

نوعه `0x05` وحمولته فارغة. تستخدم الأداة مهلة 10 ثوانٍ، وPinningCheck مهلة 30 ثانية. الـbenchmark القديم بقي بمهلة 3 ثوانٍ.

## 4. LAB 03: Admission Control

أوقف السيرفر السابق وجميع IdleClients. **الطرفية 1:**

```powershell
java -cp .\lab02-concurrent-server\build VirtualKvServer admission
```

**الطرفية 2:**

```powershell
java -cp .\lab02-concurrent-server\build AdmissionCheck 300
```

المتوقع على سيرفر جديد بلا عملاء آخرين:

```text
[ADMISSION] attempts=300 accepted=100 rejected(BUSY)= 200 failed=0
```

هذه الأعداد تُحسب من الردود الفعلية، وليست مطبوعة كقيم ثابتة. يحجز كل اتصال مقبول تصريحاً من `Semaphore(100)` باستخدام `tryAcquire()`، ولا ينتظر تصريحاً. عند الامتلاء يُقرأ أول Frame ثم يُرسل BUSY=`0x13` بنفس requestId ويُغلق الاتصال. هذا يساعد وصول BUSY بدلاً من إغلاق TCP مع بيانات غير مقروءة قد ينتج عنه RST.

التصريح يغطي **عمر الاتصال** حتى الخروج من `handleClient`. يُحرر في `finally` عند الإغلاق أو الخطأ أو انتهاء المهلة. توجد مهام افتراضية قصيرة لقراءة طلب المرفوض وإرسال BUSY، لكنها لا تدخل المعالجة العادية ولا تحمل تصريحاً. لذلك الحد 100 للاتصالات **المقبولة** وليس لكل socket أو لكل خيط رد BUSY مؤقت.

يُبقي `AdmissionCheck` الاتصالات المقبولة مفتوحة حتى تصل ردود جميع المحاولات؛ لو أغلقها فوراً لتمكن أكثر من 100 عميل من النجاح بالتتابع، وهذا لا يخالف سقف 100 في اللحظة الواحدة لكنه يصعّب العرض. تحقّق الأداة من requestId ومن BUSY، وتفصل الأخطاء عن الرفض. يمكن إعادة الأمر بعد عودة `active=0` لإثبات إعادة استخدام التصاريح.

لرؤية BUSY يدوياً: شغّل في طرفية إضافية:

```powershell
java -cp .\lab02-concurrent-server\build IdleClients 100 120
```

بعد استقرار `active=100` جرّب من طرفية أخرى:

```powershell
java -cp .\lab02-concurrent-server\build KvClient GET demo
```

المتوقع `BUSY Server Overloaded - Please Retry`. أوقف IdleClients قبل إعادة اختبار 300 محاولة.

الإغلاق المنظم: Ctrl+C يغلق listening socket، ويمنع إرسال مهام جديدة، ويمنح العمل الحالي ثانيتين، ثم يغلق sockets المتبقية ويقاطع المهام وينتظر حتى ثلاث ثوانٍ إضافية. الاتصالات المنتظرة في fixed pool تُغلق أيضاً. يمكن عرض ذلك بإيقاف السيرفر أثناء وجود IdleClients؛ يتوقف السيرفر وتظهر الاتصالات المغلقة لدى العملاء.

## 5. معنى الإحصاءات

| الحقل | المعنى |
|---|---|
| connected | sockets التي قبلها التطبيق ولم يُنهِ مهمتها بعد؛ يشمل طابور fixed والرفض المؤقت |
| active | الاتصالات التي دخلت معالج الطلبات؛ في admission لا تتجاوز 100 |
| queued | مهام الاتصال المنتظرة في fixed pool؛ في virtual يطبع 0 ولا يقيس طابور جدولة JVM |
| platform | عدد platform threads الحية حسب ThreadMXBean؛ لا يشمل virtual threads |
| success | الردود المكتوبة بنجاح، بما فيها NOT_FOUND؛ لا يحتسب BUSY |
| failed | ردود ERROR وأخطاء I/O المكتشفة؛ لا يشمل EOF الطبيعي أو كل أنواع SocketException |
| timeouts | مرات انتهاء مهلة قراءة اتصال داخل المعالج، وهي 15 ثانية |
| accepted / rejected | إجمالي قرارات القبول والرفض منذ بداية السيرفر؛ ليست أعداداً نشطة |

`Failed / Timeout` في benchmark هو فشل **من جهة العميل**، لذلك قد يكون 50 بينما `failed` في السيرفر يساوي صفراً: العميل انتظر عاملاً ولم يحصل على رد. مهلة `SO_TIMEOUT` تخص القراءة، وليست deadline كاملاً لإطار أو حماية كاملة من Slowloris. العدادات مستقلة وآمنة، لكن قراءة عدة عدادات ليست snapshot ذرياً واحداً؛ قد يظهر فرق لحظي صغير أثناء الاتصال والإغلاق.

## 6. ما الكود الذي أعرضه للمعيد؟

كل ملفات Java في الجدول داخل `lab02-concurrent-server/src/main/java`.

| المتطلب | الملف والطريقة | ماذا أشرح؟ | العرض |
|---|---|---|---|
| 8 platform threads | `ConcurrentKvServer` constructor | الوضع الافتراضي يستخدم `newFixedThreadPool(8)` وطابور executor | IdleClients 200 ثم benchmark |
| قراءة الطلب وإعادة الاستخدام | `ConcurrentKvServer.handleClient/processRequest` | نفس حلقة Frame ونفس ConcurrentHashMap وSET/GET/DEL/STATS في الوضعين | KvClient SET ثم GET |
| اتصال لكل virtual thread | `VirtualKvServer.main` وconstructor في `ConcurrentKvServer` | wrapper صغير يختار `newVirtualThreadPerTaskExecutor` دون نسخ السيرفر | 200 ثم 2000 وbenchmark |
| البروتوكول والتحقق | `Frame.readFrom/writeTo` و`processRequest` | حد 1 MiB، رفض طول سالب، UTF-8، requestId، التحقق من الحمولة | راجع Frame الموجود؛ اختبارات التحقق تجرب الإطارات الخاطئة |
| مقاييس الحمل | `ConcurrentKvServer.printMetrics` | active ذري، حجم queue وعدد platform threads | اقرأ سطر METRICS قبل/أثناء الحمل |
| الاتصالات المستمرة | `IdleClients.main/keepAlive` | اتصال لكل مهمة عميل، GET دوري، إغلاق sockets عند الخروج | راقب served/waiting |
| Carrier | `CarrierHop.main` | currentThread قبل وبعد sleep | لاحظ نفس id مع worker مختلفة |
| Pinning | `ConcurrentKvServer.slowRequest` | synchronized أو ReentrantLock وقفل لكل طلب ونوم 2000ms | PinningCheck 4 مع حاملتين |
| قياس GET | `PinningCheck.main/request` | SLOW بالتوازي وقياس System.nanoTime لطلب GET | قارن sync وlock |
| Admission Control | `ConcurrentKvServer.start` | `Semaphore(100)` و`tryAcquire` وقرار رفض فوري دون انتظار تصريح | AdmissionCheck 300 |
| BUSY | `ConcurrentKvServer.rejectClient` و`KvClient.send` | قراءة أول طلب، رد 0x13 بنفس id، ثم إغلاق | 100 اتصال ثم KvClient GET |
| تحرير التصاريح | `finally` داخل المهمة في `ConcurrentKvServer.start` | release للاتصال المقبول دائماً، حتى عند الخطأ | أعد AdmissionCheck بعد active=0 |
| الاختبار المتزامن | `AdmissionCheck.main` | start latch ثم إبقاء المقبولين حتى وصول جميع الردود | 100 accepted و200 BUSY و0 failed |
| الإغلاق | `ConcurrentKvServer.shutdown` | hook، وقف accept، فترة سماح، إغلاق ومقاطعة | Ctrl+C مع عملاء متصلين |

لإثبات أن أوامر Session 2 ما زالت تعمل، مع أحد السيرفرين:

```powershell
java -cp .\lab02-concurrent-server\build KvClient SET 'name=Ali'
java -cp .\lab02-concurrent-server\build KvClient GET name
java -cp .\lab02-concurrent-server\build KvClient DEL name
java -cp .\lab02-concurrent-server\build KvClient STATS
```

وتبقى أوامر تشغيل السيرفر التسلسلي وسيرفر المقاييس القديمين كما هي:

```powershell
java -cp .\lab01-sequential-server\build KvServer
# أوقفه قبل الأمر التالي
java -cp .\lab03-live-metrics-challenge\build LiveMetricsKvServer
```

## 7. عشرة أسئلة متوقعة مع إجابات قصيرة

1. **لماذا يوجد 200 اتصال لكن 8 فقط يخدمون؟** لأن executor يملك 8 عمال، وكل اتصال مستمر يحتجز عاملاً. اكتمال TCP لا يعني بدء المعالجة.
2. **ما الفرق بين platform وvirtual thread؟** الأولى مرتبطة بخيط نظام، والثانية تديرها JVM ويمكن أن تشارك carrier مع خيوط افتراضية كثيرة عند الانتظار.
3. **ماذا يحدث عند read بلا بيانات داخل virtual thread؟** يستخدم تنفيذ socket مسار انتظار مع poller؛ تُركن virtual thread وتتحرر carrier عادة، ثم تُستأنف عندما تصبح البيانات جاهزة. على Linux يستخدم هذا المسار epoll.
4. **ما معنى carrier وهل تتغير؟** هي platform thread التي تنفذ virtual thread حالياً؛ قد تتغير بعد الانتظار، وهذا ما يوضحه CarrierHop.
5. **لماذا لا نضع virtual threads في fixed pool؟** لأنها رخيصة ومقصودة لكل مهمة؛ جمعها في pool يعيد سقفاً غير لازم. نحد المورد المطلوب باستخدام Semaphore.
6. **ما pinning وكيف أكتشفه؟** في Java 21 قد يمنع synchronized أثناء عملية blocking تحرير carrier. أستخدم tracePinnedThreads وأقيس GET أثناء SLOW.
7. **كيف أصلح هذه الحالة؟** أستخدم ReentrantLock مع unlock في finally؛ في التجربة يظل sleep ثانيتين لكن carrier تصبح متاحة. السلوك تغير في Java 24.
8. **هل virtual threads تسرّع CPU-bound؟** لا تزيد عدد الأنوية؛ فائدتها الأساسية مع انتظار I/O. ما زالت الذاكرة والملفات والخدمات الخلفية محدودة.
9. **لماذا tryAcquire وfinally؟** الأولى تفحص وتحجز تصريحاً ذرياً دون انتظار، والثانية تضمن إعادة التصريح عند كل خروج كي لا يتناقص العدد المتاح مع الأخطاء.
10. **لماذا نقرأ قبل BUSY وكيف نغلق؟** نقرأ الطلب لتقليل خطر RST الناتج عن بيانات غير مقروءة ونرد بنفس requestId. عند الإيقاف نوقف accept ثم نعطي مهلة للعمل ثم نغلق المتبقي.

## 8. الاختبارات الفعلية وحدودها

القياسات الفعلية في `SESSION3_RESULTS.md`، ونتائج اختبارات Session 2 في `RESULTS.md` و`CHALLENGE_RESULTS.md`. سكربت `scripts/verify_session3.py` يستخدم Python 3 كأداة تحقق فقط؛ السيرفر والعملاء Java Standard Library دون تبعيات.

لتكرار التحقق بعد البناء، مع منفذ 6000 فارغ، وإذا توفر Python على Windows:

```powershell
python .\scripts\verify.py
python .\scripts\verify_session3.py
```

على جهاز Linux الذي استُخدم للتنفيذ:

```bash
PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH ./scripts/build.sh
PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH python3 scripts/verify.py
PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH python3 scripts/verify_session3.py
```

هذه قياسات localhost على Linux وJDK 21، وليست نتائج Windows. أوامر PowerShell معدة للتشغيل عندك ولم تُشغل في جلسة Windows هنا. اختلاف الأداء وعدد platform threads طبيعي. انتقال carrier غير مضمون، والاختبار يبلغ عدد الانتقالات التي رصدها فعلاً. اقرأ ملف النتائج لمعرفة ما نجح فعلياً.

## أوامر التقييم السريع أمام المعيد

بعد البناء المذكور أول الدليل، افتح ثلاث طرفيات في جذر المشروع. جميع الأوامر تستخدم localhost والمنفذ 6000.

**1. Fixed pool:**

```powershell
# الطرفية 1
java -cp .\lab02-concurrent-server\build ConcurrentKvServer
# الطرفية 3: قياس البداية
java -cp .\lab02-concurrent-server\build KvBenchmark
# الطرفية 2
java -cp .\lab02-concurrent-server\build IdleClients 200 120
# الطرفية 3: بعد served=8 waiting=192
java -cp .\lab02-concurrent-server\build KvBenchmark
```

اعرض active=8 وqueued=192. أوقف الطرفيتين 2 و1 بـCtrl+C وانتظر الإغلاق.

**2. Virtual threads:**

```powershell
# الطرفية 1
java -cp .\lab02-concurrent-server\build VirtualKvServer
# الطرفية 2
java -cp .\lab02-concurrent-server\build IdleClients 200 120
# الطرفية 3: بعد served=200
java -cp .\lab02-concurrent-server\build KvBenchmark
# أوقف الطرفية 2 وانتظر active=0، ثم فيها:
java -cp .\lab02-concurrent-server\build IdleClients 2000 120
# الطرفية 3: بعد served=2000
java -cp .\lab02-concurrent-server\build KvBenchmark
```

اعرض active وplatform. أوقف العملاء والسيرفر.

**3. Carrier وPinning:**

```powershell
# أي طرفية
java -cp .\lab02-concurrent-server\build CarrierHop
# الطرفية 1
java '-Djdk.virtualThreadScheduler.parallelism=2' '-Djdk.virtualThreadScheduler.maxPoolSize=2' '-Djdk.tracePinnedThreads=short' -cp .\lab02-concurrent-server\build VirtualKvServer sync
# الطرفية 2
java -cp .\lab02-concurrent-server\build PinningCheck 4
# أوقف السيرفر في الطرفية 1 ثم شغّل فيها:
java '-Djdk.virtualThreadScheduler.parallelism=2' '-Djdk.virtualThreadScheduler.maxPoolSize=2' '-Djdk.tracePinnedThreads=short' -cp .\lab02-concurrent-server\build VirtualKvServer lock
# الطرفية 2
java -cp .\lab02-concurrent-server\build PinningCheck 4
```

قارن زمن GET ثم أوقف السيرفر.

**4. Admission وBUSY:**

```powershell
# الطرفية 1
java -cp .\lab02-concurrent-server\build VirtualKvServer admission
# الطرفية 2
java -cp .\lab02-concurrent-server\build AdmissionCheck 300
# بعد active=0، الطرفية 2 لعرض BUSY يدوياً
java -cp .\lab02-concurrent-server\build IdleClients 100 120
# الطرفية 3: بعد active=100
java -cp .\lab02-concurrent-server\build KvClient GET demo
```

اعرض 100 قبول و200 BUSY في الاختبار ثم رد BUSY اليدوي. اضغط Ctrl+C في طرفية السيرفر أثناء بقاء العملاء لعرض الإغلاق المنظم، ثم أوقف IdleClients.
