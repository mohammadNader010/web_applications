# Session 04 — SLOW_ASYNC

إضافة الأمر `SLOW_ASYNC ms` إلى `NioKvServer.java` وفق ورقة التحدي. تبقى أوامر `SET` و`GET` و`SLOW` وردودها كما كانت؛ `SLOW` ما زال يجمد الحلقة عمدًا للمقارنة.

## التنفيذ

- يتحقق `main` من المدة ثم يرسل العمل إلى `ExecutorService` بأربعة workers. ينفذ worker `Thread.sleep(ms)` ويضع completion في `ConcurrentLinkedQueue` ثم يستدعي `selector.wakeup()`.
- تسحب الحلقة النتيجة وترد بـ`OK Slept <ms> ms (async)`. الكتابة تبقى على `main` عبر output buffer و`OP_WRITE` حتى تُرسل كل البايتات؛ لا يكتب worker مباشرة إلى القناة حتى لا تتداخل الردود أو تضيع partial writes.
- يتوقف استقبال أوامر الاتصال نفسه حتى اكتمال الطلب وتصريف الرد، مع حفظ الأوامر التي وصلت معه في input buffer. تبقى الاتصالات الأخرى قابلة للخدمة. تُحفظ ردود الطلبات المتتابعة بالترتيب، بما فيها عدة أوامر async.
- الصيغة غير الرقمية أو المفقودة أو overflow تعطي `ERROR Format: SLOW_ASYNC ms`، والسالب يعطي `ERROR SLOW_ASYNC duration must be non-negative`. الصفر مقبول.
- يوجد `try/catch` للعمل الخلفي وللكتابة عند completion؛ إغلاق العميل لا يوقف الخادم. يُلغى key ويُغلق socket عند خطأ I/O. أثناء إنهاء الحلقة يستدعي الخادم `shutdownNow()` لإيقاف العمال.

الخريطة وحالة الاتصال تظلان مملوكتين لـ`main`، لذلك لا تحتاج `HashMap` إلى تغيير. أربعة طلبات بطيئة يمكنها العمل معًا؛ الطلبات الإضافية تنتظر في طابور executor دون حجب الحلقة. الطابور غير محدود في هذا المثال التعليمي، وليس آلية admission control للإنتاج.

## التجربة اليدوية

من جذر المستودع باستخدام JDK 21:

```bash
./scripts/build_session04.sh
java -cp session04-java-nio/lab01-nio-server/build NioKvServer
```

في طرفية ثانية:

```bash
java -cp session04-java-nio/lab02-freeze-the-loop/build:session04-java-nio/lab01-nio-server/build LatencyProbe 200
```

وفي طرفية ثالثة:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioClient
```

أرسل `SLOW 3000`: تتأخر عينة probe أثناء الحجب. أرسل بعده `SLOW_ASYNC 3000`: يبقى probe مستجيبًا، ويظهر رد العميل بعد ثلاث ثوانٍ. جرّب `SLOW_ASYNC abc` لمشاهدة خطأ الصيغة.

أرسل `SLOW_ASYNC 5000` ثم شغّل فورًا في طرفية رابعة:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioLoadTest 50 1
```

المطلوب `OK: 50 | FAILED: 0` وزمن `clients answered in` أقل من 1000ms؛ زمن العملية الكامل يشمل بدء JVM وhold ثانية واحدة.

## التحقق التلقائي

```bash
python3 scripts/verify_session04.py --quick
python3 scripts/verify_session04.py
```

كلا الوضعين يجرب المدد الحقيقية للتحدي 3000/5000ms. الوضع الكامل يعيد أيضًا تجارب baseline الطويلة. [نتائج التحدي الفعلية](CHALLENGE_RESULTS.md)؛ [نتائج baseline التاريخية](RESULTS.md).
