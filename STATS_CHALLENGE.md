# تعديل اللابات وفق ورقة Live Server Metrics

المصدر: [ورقة التحدي](docs/session2-lab-challenge.pdf). التنفيذ المطلوب موجود في `lab02-concurrent-server/src/main/java/ConcurrentKvServer.java`، ونفس الأمر مدعوم في سيرفر Lab 03. لم يتغير `Frame.java` ولا كود Lab 01.

## التغييرات

- أمر `STATS = 0x04` مع payload فارغة.
- رد `OK = 0x10` بصيغة دقيقة `active:X,total:Y` ويحمل requestId نفسه.
- `AtomicInteger activeConnections`: يزيد عندما يبدأ العامل خدمة الاتصال، وينقص في finally بعد EOF أو reset أو timeout أو استثناء.
- `AtomicLong totalRequests`: يزيد مرة لكل طلب صالح عند بدء معالجته، قبل بناء الرد. STATS يحسب نفسه، فتكون أول إجابة على سيرفر جديد `active:1,total:1`.
- فُسرت «الطلبات الصالحة» بأنها SET بصيغة صحيحة، وGET وDEL، وSTATS فارغ. الطلب غير المعروف وSET المشوه وSTATS غير الفارغ والإطار المرفوض لا تزيد total. GET/DEL لمفتاح غائب طلبان صالحان ويُحسبان.
- قراءة كل عداد ذرية؛ قراءة زوج العدادات ليست لقطة ذرية مشتركة أثناء الضغط.
- `KvClient` في Lab 02 و03 يدعم STATS والوضع التفاعلي مع إبقاء الاتصال مفتوحاً.

## تجربة ورقة التحدي حرفياً

من جذر المشروع، ابنِ اللابات ثم شغّل السيرفر في طرفية منفصلة:

```bash
cd /home/mohammed/Work/web_programming_java
./scripts/build.sh
java -cp lab02-concurrent-server/build ConcurrentKvServer
```

ابدأ بسيرفر جديد دون benchmark سابق، لأن total تراكمي. في الطرفية الأولى للعميل:

```bash
java -cp lab02-concurrent-server/build KvClient --interactive
```

اكتب `STATS` ثم Enter. يظهر `OK active:1,total:1`. اترك الاتصال مفتوحاً.
في طرفية ثانية شغّل نفس العميل التفاعلي واكتب `STATS`. يظهر `OK active:2,total:2`.
اضغط Ctrl+C في طرفية العميل الثاني، ثم ارجع للأول واكتب `STATS`. يظهر `OK active:1,total:3` إذا لم تُرسل طلبات أخرى.

نفذ الخطوات خلال مهلة القراءة 15 ثانية، أو أرسل STATS من العميل الأول لإبقائه نشطاً؛ كل استعلام إضافي يزيد total.
أداة العميل تطبع `OK ` للعرض، أما payload على الشبكة فهي `active:X,total:Y` فقط.

يمكن أيضاً إرسال طلب واحد ثم إغلاق الاتصال:

```bash
java -cp lab02-concurrent-server/build KvClient STATS
java -cp lab02-concurrent-server/build KvClient STATS localhost 6001
```

الأمر ذو الطلب الواحد لا يصلح وحده لتجربة إبقاء العميل الأول متصلاً. لتجربة Lab 03 استخدم نفس الأوامر مع تغيير المسار والسيرفر إلى `LiveMetricsKvServer`.

## ملاحظات التكامل

أوامر الحزمة `java lab02.ConcurrentKvServer` في الورقة مثال لتنظيم مختلف. المشروع الحالي بلا package ويُبنى إلى build، لذلك استخدم أوامر `-cp` أعلاه.
الاتصال في طابور الـpool لا يدخل active حتى يبدأ عامل خدمته، بحسب موضع الزيادة المطلوب في الورقة. انقطاع TCP بـFIN/RST يُكتشف عند القراءة أو الكتابة ثم ينفذ finally؛ انقطاع الشبكة الصامت لا يمكن اكتشافه فوراً، وتساعد مهلة القراءة هنا على تحرير العامل.

## التحقق

```bash
python3 scripts/verify.py
```

يشمل التحقق التسلسل الأول والثاني، reset فعلي عبر SO_LINGER، EOF وإطاراً مقطوعاً وطولاً غير مقبول ومهلة قراءة، وعدم احتساب الأوامر غير الصالحة، و480 طلباً صالحاً من ستة عملاء متزامنين دون ضياع زيادة، وعدم احتساب الاتصالات المنتظرة ضمن active، وتجربة العميل التفاعلي. يظل فحص SET/GET/DEL وUTF-8 وتجارب benchmark السابقة فعالاً.

نتائج التحدي في [CHALLENGE_RESULTS.md](CHALLENGE_RESULTS.md)، وقياسات benchmark في [RESULTS.md](RESULTS.md).
