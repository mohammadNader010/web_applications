# لابات Session 02 — Multithreading

أُضيفت لابات Session 3 إلى نفس المشروع. دليل التشغيل والتقييم بالعربية: [SESSION3_README.md](SESSION3_README.md).

تحدّي Session 3 بسعة 50 ورد BUSY: [SESSION3_CHALLENGE.md](SESSION3_CHALLENGE.md).

حلول جاهزة للتشغيل مبنية على `Session02-Multithreading.pdf` الموجود في نفس المجلد.

- `lab01-sequential-server`: السيرفر التسلسلي `KvServer` وتجارب تعطيله بعميل صامت.
- `lab02-concurrent-server`: السيرفر `ConcurrentKvServer` مع 8 عمال و`ConcurrentHashMap`.
- `lab03-live-metrics-challenge`: سيرفر `LiveMetricsKvServer` يضيف إحصاءات حيّة آمنة بين الخيوط.

**تحديث ورقة التحدي:** طُبّقت متطلبات `docs/session2-lab-challenge.pdf` على `ConcurrentKvServer` في Lab 02، ووُحّدت نسخة Lab 03 معها. أضيف STATS=`0x04` بحمولة فارغة ورد `active:X,total:Y`، مع عدادين ذريين. الطباعة الدورية والإغلاق المنظم في Lab 03 إضافتان فوق المطلوب. تفاصيل التجربة في [STATS_CHALLENGE.md](STATS_CHALLENGE.md).

كل لاب مستقل وفيه `src/main/java`، ويمكن فتحه في IntelliJ وتحديد المجلد كمصدر Java.
لا يحتاج Maven أو Gradle أو أي مكتبات خارجية. المتطلب JDK 21 أو أحدث.

## البناء

من هذا المجلد:

```bash
./scripts/build.sh
```

أو داخل `src/main/java` لأي لاب، مثل تعليمات المحاضرة:

```bash
javac -encoding UTF-8 *.java
java KvServer
```

للابتعاد عن خلط الملفات المجمّعة مع الكود، الأوامر التالية تعتمد مجلدات `build` التي ينشئها سكربت البناء.

## Lab 01 — السيرفر التسلسلي

في الطرفية الأولى:

```bash
java -cp lab01-sequential-server/build KvServer
```

في طرفية ثانية:

```bash
java -cp lab01-sequential-server/build KvBenchmark
```

النتيجة المتوقعة: نجاح 50/50. ثم شغّل في طرفية ثالثة:

```bash
java -cp lab01-sequential-server/build SilentClient
```

اتركه متصلاً وأعد تشغيل `KvBenchmark`: المتوقع 0/50 خلال نحو 3 ثوانٍ.
اضغط Enter في طرفية العميل الصامت، ثم أعد الاختبار: يرجع السيرفر لخدمة الطلبات.
العميل الصامت قد يُفصل تلقائياً بعد 30 ثانية؛ نفذ التجربة قبل ذلك.

السبب: الاتصال الثاني قد يكتمل ضمن TCP backlog، لكن الخيط الوحيد ما زال يقرأ من اتصال العميل الأول ولا يصل إلى `accept()` التالي.

## Lab 02 — السيرفر المتزامن

أوقف السيرفر السابق بـ Ctrl+C أولاً، ثم:

```bash
java -cp lab02-concurrent-server/build ConcurrentKvServer
```

وفي طرفية ثانية:

```bash
java -cp lab02-concurrent-server/build KvBenchmark
```

نجاح متوقع: 50/50. شغّل عميلاً صامتاً في طرفية إضافية وأعد الاختبار:

```bash
java -cp lab02-concurrent-server/build SilentClient
```

المتوقع بقاء النجاح 50/50 لأن العميل يحتجز عاملاً واحداً وتبقى سبعة عوامل.
للتجربة الأخيرة، أغلق العميل السابق ثم افتح 8 عملاء صامتين في 8 طرفيات وأعد الاختبار مباشرة.
المتوقع 0/50 إذا كانت العوامل الثمانية مشغولة طوال مهلة الاختبار (3 ثوانٍ).
مهلة قراءة العامل 15 ثانية؛ بعد انتهاء مهلات العملاء تتحرر العوامل، لذلك توقيت التجربة مهم.

## Lab 03 — الإحصاءات الحية

أوقف أي سيرفر سابق ثم:

```bash
java -cp lab03-live-metrics-challenge/build LiveMetricsKvServer
```

وفي طرفية ثانية:

```bash
java -cp lab03-live-metrics-challenge/build KvBenchmark
```

تظهر كل ثانية أسطر مثل:

```text
[METRICS] accepted=50 active=0 queued=0 requests=50 errors=0 timeouts=0 keys=50
```

هذا مثال على شكل الخرج؛ القيم تتغير بحسب الطلبات. شرح العدادات وخطوات التجربة في README داخل اللاب الثالث.

## تجربة الأوامر يدوياً

مع تشغيل أي سيرفر، استخدم `KvClient` من مجلد بناء اللاب الموافق:

```bash
java -cp lab02-concurrent-server/build KvClient SET 'name=محمد'
java -cp lab02-concurrent-server/build KvClient GET name
java -cp lab02-concurrent-server/build KvClient DEL name
java -cp lab02-concurrent-server/build KvClient GET name
```

الخرج: `OK` ثم `OK محمد` ثم `OK` ثم `NOT_FOUND`.
أداة `KvClient` إضافة لتسهيل التجربة وليست كوداً معروضاً في الـPDF.

العنوان الافتراضي `localhost` والمنفذ `6000`. يمكن تمرير منفذ للسيرفر، وعنوان ومنفذ للأدوات:

```bash
java -cp lab02-concurrent-server/build ConcurrentKvServer 6001
java -cp lab02-concurrent-server/build KvBenchmark localhost 6001
java -cp lab02-concurrent-server/build SilentClient localhost 6001
java -cp lab02-concurrent-server/build KvClient SET 'x=1' localhost 6001
```

## بروتوكول الاتصال

الإطار الثنائي بترتيب big-endian: نوع 1 بايت، ثم requestId عدد 4 بايت، ثم طول البيانات عدد 4 بايت، ثم البيانات UTF-8.
الطول بعدد البايتات، وبحد أقصى 1 MiB. أنواع الطلبات SET=`0x01`، GET=`0x02`، DEL=`0x03`.
وفي اللابين 02 و03 أضيف STATS=`0x04` بحمولة فارغة. الردود OK=`0x10`، NOT_FOUND=`0x11`، ERROR=`0x12`. الرد يحتفظ بنفس requestId.

أصل كود اللابين الأول والثاني مأخوذ من شرائح المصدر، مع إضافة منفذ اختياري، ثم إضافة عدادات STATS إلى اللاب الثاني بحسب ورقة التحدي. أضيف للـbenchmark مهلة اتصال 3 ثوانٍ وفحص requestId؛ بقي عدد العملاء 50 ومهلة القراءة 3 ثوانٍ.

## التحقق والنتائج

```bash
./scripts/build.sh
python3 scripts/verify.py
```

يحتاج سكربت التحقق Python 3 فقط إضافة إلى Java. يشغّل سيرفرات على منافذ اختبار، يجرب البروتوكول وحالات العملاء الصامتين، ويتحقق من مهلة الـ15 ثانية في اللاب الثالث. يستغرق عادة نحو دقيقة مع فحص مهل القراءة وحالات STATS، ثم يغلق عملياته ويكتب قياسات فعلية في [RESULTS.md](RESULTS.md) وتحقق التحدي في [CHALLENGE_RESULTS.md](CHALLENGE_RESULTS.md).

ملاحظات لفهم المثال: الـfixed thread pool يحدد عدد العمال، لكن طابوره غير محدود في كود المحاضرة وهنا؛ لذلك لا يضمن سقفاً لذاكرة الاتصالات المنتظرة. و`SO_TIMEOUT` يحدد الانتظار في القراءة ولا يطبق مهلة كلية للطلب، فلا يمنع Slowloris بمفرده. اللابات لا تدّعي إضافة هذه الحماية.

## أجوبة أسئلة المراجعة

1. **Connected وServed:** الأولى اكتمال اتصال TCP لدى النظام؛ الثانية بدء التطبيق قراءة الطلب ومعالجته.
2. **start وrun:** `start()` ينشئ خيط تنفيذ جديداً؛ `run()` استدعاء عادي على الخيط الحالي، فيعود التنفيذ تسلسلياً.
3. **Check-Then-Act:** فحص قيمة ثم تعديلها عمليتان يمكن لخيط آخر التدخل بينهما. استخدم `compute` أو `merge` أو عداداً ذرياً أو قفلاً يحمي العملية كاملة. `ConcurrentHashMap` وحدها لا تجعل تسلسل `get` ثم `put` ذرياً.
4. **Slowloris:** وصول بايتات متباعدة يمكن أن يبقي كل قراءة ضمن `SO_TIMEOUT` بينما يستغرق الإطار زمناً طويلاً؛ يلزم deadline كلي للطلب.
5. **لماذا pool؟** يعيد استخدام الخيوط ويحدد عددها ويقلل كلفة إنشائها وتبديلها. يلزم أيضاً التفكير بسعة الطابور والتعامل مع الحمل الزائد في تطبيق إنتاجي.

## Session 04 — Java NIO & Event Loop

أُضيفت لابات مستقلة ببروتوكول **UTF-8 text lines**: السيرفر `NioKvServer` بخيط `main` و`Selector`، عميل تفاعلي، اختبار 50 عميلًا، وتجربة تجميد الحلقة بواسطة `SLOW` و`LatencyProbe`. لا تستخدم `Frame.java` أو عملاء البروتوكول الثنائي أعلاه. أوقف أي سيرفر قديم على 6000 قبل تشغيلها.

- [دليل Session 04](session04-java-nio/README.md)
- [Lab 01 — NIO KV Server](session04-java-nio/lab01-nio-server/README.md)
- [Lab 02 — Freeze the Event Loop](session04-java-nio/lab02-freeze-the-loop/README.md)
- [نتائج التشغيل](session04-java-nio/RESULTS.md)

```bash
./scripts/build_session04.sh
java -cp session04-java-nio/lab01-nio-server/build NioKvServer
# في طرفية ثانية:
java -cp session04-java-nio/lab01-nio-server/build NioClient
# بعد إيقاف السيرفر اليدوي، تحقق كامل أو سريع:
python3 scripts/verify_session04.py
python3 scripts/verify_session04.py --quick
```

استخدم JDK 21. البناء القديم `scripts/build.sh` بقي كما هو؛ نتائج واختبارات الجلسات السابقة محفوظة. تحدي [SLOW_ASYNC](session04-java-nio/CHALLENGE.md) مطبق في commit مستقل بعد baseline على `feat/session04-java-nio`.
