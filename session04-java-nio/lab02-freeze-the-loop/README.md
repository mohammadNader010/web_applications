# Lab 02 — Freeze the Event Loop

الهدف: طلب `SLOW` من عميل يؤخر GET لعميل آخر، رغم أن الشبكة non-blocking. نعيد استخدام `NioKvServer` من Lab 01 دون نسخة ثانية؛ `SLOW` يبقى على main، وworkers مخصصة لأمر التحدي `SLOW_ASYNC`.

## التجربة اليدوية حسب المحاضرة

من جذر المستودع باستخدام JDK 21:

```bash
./scripts/build_session04.sh
java -cp session04-java-nio/lab01-nio-server/build NioKvServer
```

في طرفية ثانية:

```bash
java -cp session04-java-nio/lab02-freeze-the-loop/build:session04-java-nio/lab01-nio-server/build LatencyProbe 200
```

العدد **200 هو عدد الطلبات**. يرسل probe أولًا `SET probe=alive` ثم يقيس GET ويطبع RTT، وينتظر 200ms بين الرد والطلب التالي. لذلك التشغيل نحو 40 ثانية **مضافًا إليه** أي زمن blocking. على Windows استخدم `;` بدل `:` في classpath.

في طرفية ثالثة:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioClient
```

أرسل `SLOW 3000` بعد ظهور عدة عينات baseline. سترى gap في probe ثم RTT مرتفعًا مع علامة `FROZEN` عند 500ms أو أكثر. الطلب الذي يصل أثناء sleep ينتظر ما تبقى منه، لذلك قد يقيس أقل من 3000ms. العينات التالية تظهر recovery.

بعد انتهاء العملية، قِس load بدون حجب:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioLoadTest 50 1
```

ثم أرسل `SLOW 10000` من NioClient وشغّل نفس load test فورًا في طرفية رابعة. زمن إجابات العملاء سيرتفع بما يتناسب مع الجزء المتبقي من sleep؛ الاتصال TCP قد يكتمل في kernel، لكن معالجة SET/GET تنتظر عودة `main`.

لمنفذ اختياري: `LatencyProbe 200 localhost 6001`.

## تفسير النتيجة

`Thread.sleep()` هنا يعمل داخل `processCommand()` على خيط Event Loop نفسه. أثناءه لا تُعالج keys الجاهزة، بما فيها accept/read/write لبقية العملاء. `SocketChannel` غير الحاجب لا يجعل منطق التطبيق غير حاجب تلقائيًا.

لا يوجد handler موازٍ ينقذ GET؛ التعافي يحصل عند انتهاء sleep وعودة الحلقة إلى dispatch. الخريطة لا تحتاج concurrent collection لأن جميع الأوامر متسلسلة.

أُضيف الحل في أمر `SLOW_ASYNC` باستخدام workers وcompletion queue و`selector.wakeup()`؛ `SLOW` يبقى كما هو لإظهار الفرق. أعد التجربة باستخدام `SLOW_ASYNC 3000`، ثم `SLOW_ASYNC 5000` مع load بـ50 عميلًا. انظر [تفاصيل التحدي](../CHALLENGE.md).

## إعادة التجربة آليًا

```bash
python3 scripts/verify_session04.py
```

يشغل 50 عميلًا لمدة 60 ثانية، ثم probe بـ200 طلب، ويرسل SLOW 3000 ويقيس GET مستقلًا أثناءه، ثم SLOW 10000 مع load بـ50 عميلًا وhold ثانية واحدة. يطبع baseline/block/recovery ونتائج الأدوات الحقيقية. قياس wall time حول load يشمل JVM startup وhold؛ سطر `clients answered in` داخل الأداة يستثني hold وبدء JVM. لا تخلط القياسين.

التحقق يستخدم log `SLOW begin` لإثبات أن الحجب بدأ قبل إرسال الطلبات الأخرى، وحدًا نسبيًا واسعًا لاختبار التأخير بدل إلزام الجهاز بقياس slide محدد. [القياسات الفعلية](../RESULTS.md).
