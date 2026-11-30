# Session 04 — Java NIO & Event Loop

تطبيق لابي المحاضرة: **NIO KV Server** و**Freeze the Event Loop**. المتطلب JDK 21 وPython 3 للتحقق، بدون مكتبات خارجية. المصدر الذي قُرئ: `Session04-Java-NIO.pdf`، للدكتور Ahmad Alhamwi، الموجود محليًا في `/home/mohammed/Downloads/Telegram Desktop/`؛ كود السيرفر في الصفحات 30–36، والعميل والـload test في 37–41، وتجربة Lab 02 والـprobe في 42–44. ملف المحاضرة خارج المستودع.

## الهدف والمقارنة

نتعلم كيف يخدم **application thread واحد** عدة اتصالات باستخدام non-blocking channels، وكيف يؤدي طلب بطيء واحد إلى تأخير الجميع.

| النموذج | أين ينتظر الاتصال؟ | تنظيم التنفيذ | الخطر الذي نجربه |
| --- | --- | --- | --- |
| Blocking I/O + fixed pool | داخل `read()` على worker | ثمانية workers في Session 02 | الاتصالات الخاملة تشغل كل العمال |
| Virtual Threads | JVM يوقف virtual thread مؤقتًا عند الانتظار المدعوم | task لكل اتصال في Session 03 | pinning على JDK 21 والحمل غير المحدود |
| Java NIO | `Selector.select()` ينتظر جاهزية القنوات | main Event Loop في Session 04 | أي عمل حاجب داخل handler يؤخر الجميع |

يوجد في JVM خيوط نظام مثل GC وJIT؛ عبارة «خيط واحد» تخص معالجة اتصالات التطبيق، ولا تعني أن عملية JVM تحتوي OS thread واحدًا فقط.

## الأدوات ودورة التنفيذ

- `ServerSocketChannel`: يستقبل الاتصالات؛ يُسجّل مع `OP_ACCEPT`.
- `SocketChannel`: قناة كل عميل؛ `configureBlocking(false)` يجعل `read()` يرجع فورًا: عدد موجب للبايتات، صفر عند عدم توفر بيانات، و`-1` عند EOF.
- `Selector`: ينتظر readiness للقنوات المسجلة؛ هذا ليس busy polling. تنفيذ JDK على Linux عادةً يستخدم epoll.
- `SelectionKey`: يربط القناة بـinterest set وحالة الاتصال. `selectedKeys()` يحتوي ready keys؛ يجب إزالة كل key بعد أخذه، ثم إلغاؤه عند إغلاق القناة.
- `ByteBuffer`: يخزن bytes مع `position` و`limit`. لكل اتصال buffer مستقل، فلا تختلط أنصاف طلبات العملاء.

ترتيب الـReactor هو: **register → select → dispatch → handle**. السيرفر يسجل القناة، ينتظر حدثًا، يأخذ keys الجاهزة، ثم ينفذ `handleAccept` أو `handleRead` أو `handleWrite` على `main`.

### flip / compact / clear

1. يبدأ input buffer بوضع الكتابة: `position=0` و`limit=capacity`.
2. `SocketChannel.read(buffer)` يضيف البيانات ويحرك `position`.
3. `flip()` يجعل `limit` مساويًا لنهاية البيانات و`position=0` حتى نقرأها.
4. نعالج الأسطر المنتهية بـLF فقط. UTF-8 يُفك بعد اكتمال السطر، بما فيه الأحرف التي وصلت على دفعات.
5. `compact()` ينقل الجزء غير المكتمل إلى البداية ويعيد buffer لوضع الكتابة مع الاحتفاظ بهذه البايتات.
6. `clear()` يعيد المؤشرات إلى كامل السعة دون مسح البايتات فعليًا. استخدامه بدل `compact()` هنا يفقد الجزء غير المكتمل منطقيًا.

`MAX_LINE=1024` بايت **مع LF** كما في buffer المحاضرة؛ أقصى محتوى 1023 بايت. امتلاء buffer دون LF ينتج `ERROR Line too long` ثم إغلاق الاتصال بعد إرسال الرد.

### OP_WRITE وحالة الاتصال

الـattachment من النوع `Connection` يحتوي input buffer وoutput buffer وعلامة closing. لأن `SocketChannel.write()` قد يكتب جزءًا فقط، نحتفظ بالباقي ونراقب `OP_WRITE` حتى ينتهي. بعدها نرجع إلى `OP_READ`، ولا نترك `OP_WRITE` فعالًا أثناء الخمول حتى لا يحصل spinning.

نوقف القراءة لهذا العميل أثناء تصريف الرد؛ هذا يبقي output batch محدودًا ولا يسمح بطابور ردود متزايد لعميل لا يقرأ. بقية العملاء تظل قابلة للخدمة. أُضيف pool من أربعة workers لأمر `SLOW_ASYNC` فقط؛ كل عمليات القنوات والخريطة تبقى على `main`.

## البروتوكول المستقل

Session 04 يستخدم UTF-8 text lines، وليس `Frame.java` أو البروتوكول الثنائي القديم:

```text
SET name=Ali     -> OK Stored
GET name         -> OK Ali
GET missing      -> NOT_FOUND
SLOW 3000        -> OK Slept 3000 ms
SLOW_ASYNC 3000  -> OK Slept 3000 ms (async)
```

كل أمر ورد ينتهي بـ`\n`. CRLF مقبول، وتُتجاهل الأسطر الفارغة كما في المحاضرة. الأوامر case-sensitive. `SET` يقسم عند أول `=`، ويدعم القيمة الفارغة؛ تُرفض المفاتيح الفارغة أو المؤلفة من whitespace. `SLOW` يقبل `long` غير سالب؛ لا نضع سقفًا تعليميًا إضافيًا، لذلك تجنب مددًا هائلة. أدوات العميل لها read timeout قدره 30 ثانية. `QUIT` أمر محلي في `NioClient` يغلق الاتصال.

كل server instance له `HashMap` في الذاكرة فقط؛ لا توجد مشاركة بيانات مع الجلسات السابقة أو تخزين دائم. التعامل مع الخريطة آمن هنا لأن التنفيذ على خيط واحد.

## التشغيل

من جذر المستودع، استخدم JDK 21، مثلًا على هذا الجهاز:

```bash
export PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH
./scripts/build_session04.sh
java -cp session04-java-nio/lab01-nio-server/build NioKvServer
```

في طرفية ثانية:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioClient
```

المزيد: [Lab 01](lab01-nio-server/README.md) و[Lab 02](lab02-freeze-the-loop/README.md).

المنفذ الافتراضي 6000، والـbind على wildcard address كما في المحاضرة؛ أوقف سيرفرات الجلسات الأخرى قبل تشغيله. يمكن تمرير منفذ مختلف إلى `NioKvServer`، مع host وport اختياريين لأدوات العملاء.

## التحقق

```bash
./scripts/build_session04.sh
python3 scripts/verify_session04.py --quick
python3 scripts/verify_session04.py
```

الوضع الكامل يشغل `NioLoadTest 50 60` و`LatencyProbe 200` مع `SLOW 3000` و`SLOW 10000`؛ يستغرق نحو دقيقتين أو أكثر حسب الجهاز. الوضع السريع يستخدم hold ثانية واحدة وSLOW أقصر. لا يحل الوضع السريع محل تجربة المحاضرة الكاملة.

التحقق يشغل السيرفر على منفذ اختبار مؤقت، ويفحص protocol validation، streaming، UTF-8، حدود السطر، FIN/RST، 50 اتصالًا خاملًا، إغلاقها، interactive client، backpressure حقيقي لأكثر من 8 MiB من الردود، وتجمد الحلقة والتعافي. يستخدم `jcmd Thread.print` من JDK لإثبات أن `main` ينتظر داخل Selector ودون workers قبل أول طلب async؛ فحص التحدي يثبت بقاء `main` داخل Selector أثناء انتظار worker. العمليات والاتصالات تُغلق في `finally`، وفشل assertion يرجع exit code غير صفري. لا يعيد كتابة نتائج الجلسات السابقة.

انظر [RESULTS.md](RESULTS.md) للقياسات الفعلية وحدودها. نتائج latency ليست ضمانًا للأداء، وعلامة `FROZEN` في probe مجرد مؤشر تعليمي عند 500ms.

## الفروق المقصودة عن source المحاضرة

- أصلحنا خطر single-write بإضافة output state و`OP_WRITE`، مع إيقاف قراءة الاتصال مؤقتًا حتى تصريف الرد. يبقى كل شيء على `main`.
- أضفنا رفض `SLOW` السالب بدل أن يرمي `IllegalArgumentException` ويُنهي الحلقة؛ overflow أو النص غير الرقمي يعطي ERROR.
- أضفنا port/host اختياريين للعزل في الاختبارات، TCP_NODELAY، read/connect timeouts في الأدوات، validation للردود وexit failure في load test.
- في load test نستخدم start latch، ثم hold مشترك بعد وصول نتائج الجميع؛ هذا يضمن بقاء كل الاتصالات الناجحة مفتوحة طوال المدة، ويمنع double-counting الموجود في مسار الاستثناء بكود الشرائح.
- أضفنا logs لبداية ونهاية SLOW لتزامن الاختبارات مع دخول handler فعليًا، وقياسات أدق بالميلي ثانية.
- أبقينا `SLOW` حاجبًا للمقارنة، وأضفنا `SLOW_ASYNC` في commit التحدي المستقل.

## تحدي SLOW_ASYNC

التحدي مطبق على نفس الفرع `feat/session04-java-nio` بعد baseline `95cecd7`، دون تغيير ردود `SET` و`GET` و`SLOW`. التفاصيل والتجربة اليدوية في [CHALLENGE.md](CHALLENGE.md)، والقياسات في [CHALLENGE_RESULTS.md](CHALLENGE_RESULTS.md).

التحقق السريع والكامل يشملان أيضًا `SLOW_ASYNC 3000` مع probe وGET مستقل، و`SLOW_ASYNC 5000` مع 50 عميلًا يجب أن يجيبوا خلال أقل من ثانية، وترتيب الطلبات وUTF-8 وإغلاق العميل أثناء الانتظار.
