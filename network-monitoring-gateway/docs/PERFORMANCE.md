# تقييم الأداء الفعلي

## المنهجية

النتائج التالية من تشغيل فعلي بتاريخ **2026-11-28**، وهي run واحدة لكل نموذج وحمل، وليست متوسط تكرارات كثيرة. المصدر الآلي [benchmark-results.jsonl](benchmark-results.jsonl). تُنشئ الأداة worker JVM جديدة لكل Gateway وتنتظر إغلاقها قبل بدء التالية. المحاكي يعمل في JVM الأب، والخادم وحده في JVM المقاسة. لا تتنافس الخوادم الثلاثة في الوقت نفسه.

- الجهاز: AMD Ryzen 7 4800H، 8 cores /16 logical CPUs، RAM نحو15GiB، Linux x86_64 `7.2.5-3-omarchy`، Maven3.10.0، OpenJDK21.0.12.1.
- JVM flags الموحدة: `-Xms64m -Xmx256m -Xss512k -XX:ActiveProcessorCount=4`. الخيار الأخير يضبط تصور JVM للمعالجات ولا يثبت CPU affinity. الأب يستخدم `ActiveProcessorCount=4` أيضاً.
- TCP loopback،10/50/100/500 جهاز، heartbeat كل100ms وmetrics كل100ms، CPU/memory threshold85، seed42، واحتمال fault0. payload schema وتوليد القيم متطابقان.
- انتظار التسجيل حتى10s، ثم warm-up2s، ثم measurement5s. GET_STATUS لكل جهاز ONLINE كل500ms؛ ticks الإدارة كل25ms. الرد ACK يقاس عند استلامه داخل DeviceService.
- `messagesPerSecond`: فرق received / elapsed monotonic seconds؛ يشمل HEARTBEAT وMETRIC وALERT وACK. ليست هذه تجربة أقصى throughput: معدل الإرسال محدود عمداً للمقارنة تحت workload متساوٍ.
- latency: من إنشاء COMMAND إلى معالجة ACK في الخادم، بما فيه mailbox والانتظار والشبكة والمحاكي. percentiles بطريقة nearest rank على ACKs المكتملة خلال نافذة القياس. ليست TCP ping أو metric one-way latency. العدد موجود في JSONL؛ عند10 أجهزة نحو100 sample فقط لذا p99 حساس للضوضاء.
- CPU: فرق process CPU duration / elapsed wall time ×100؛100% تعني نواة واحدة ويمكن تجاوزه. لا يشمل الأب/المحاكي.
- Heap وRSS: أعلى عينة كل نحو25ms خلال القياس؛ heap من MemoryMXBean، RSS من `/proc/self/status` الخاص بالـworker. ليست أعلى قيمة مضمونة بين العينات، وRSS يتضمن stacks وJVM/native memory وليس heap فقط.
- `peakPlatformThreads`: عدد Java platform threads من ThreadMXBean بما فيها service threads الظاهرة، ولا يشمل virtual threads ولا كل native GC threads. الجدول يعرض `peakApplicationPlatformThreads` تحديداً: main measurement/management وacceptor وmonitor وdevice handlers أوnio-event-loop. يعرض virtual connection tasks منفصلة وفق active connections؛ لا يدعي ThreadMXBean أنه يعد virtual threads.
- successfulConnections = accepted sockets منذ البدء؛ failedConnections = simulator connection/transport failures خلال المحاولة؛ unconnectedDevices يحصي العدد الناقص عند نهاية القياس. disconnect/errors هما فرق counters أثناء measurement. تُلتقط النتائج قبل إنهاء المحاكي والخادم، فلا تُحسب عملية التنظيف كفشل حمل.

## إعادة الإنتاج

من `network-monitoring-gateway`:

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
./scripts/build.sh
./scripts/benchmark.sh --counts 10,50,100,500 --warmup-seconds 2 --seconds 5
python3 scripts/benchmark-table.py docs/benchmark-results.jsonl
```

للتكرار الأطول أو أحمال أعلى استخدم `--seconds 30 --warmup-seconds 10 --counts 500,1000 --output docs/benchmark-local.jsonl`. الخيار `--modes platform,virtual,nio` يحدد النماذج وترتيبها. احفظ output جديداً لتجنب الكتابة فوق النتائج المرفقة. لا تقارن نتائج من أجهزة أو JVM flags أو durations مختلفة على أنها تجربة واحدة.

## النتائج المسجلة

| Model | Devices | Connected / failed attempts | msg/s | p50 / p95 / p99 ms | CPU % of one core | Heap / RSS MiB | App platform / virtual tasks | Disconnect / errors |
|---|---:|---:|---:|---:|---:|---:|---:|---:|
| platform | 10 | 10 / 0 | 226.4 | 6.23 / 25.43 / 25.70 | 17.3 | 23.6 / 94.2 | 13 / 0 | 0 / 0 |
| virtual | 10 | 10 / 0 | 227.5 | 2.83 / 24.13 / 24.48 | 20.8 | 23.7 / 92.9 | 3 / 10 | 0 / 0 |
| nio | 10 | 10 / 0 | 226.4 | 1.51 / 2.00 / 2.04 | 13.3 | 18.7 / 84.4 | 2 / 0 | 0 / 0 |
| platform | 50 | 50 / 0 | 1148.4 | 16.49 / 25.23 / 26.43 | 32.5 | 37.1 / 128.5 | 53 / 0 | 0 / 0 |
| virtual | 50 | 50 / 0 | 1150.3 | 11.56 / 23.53 / 24.02 | 37.7 | 38.1 / 130.2 | 3 / 50 | 0 / 0 |
| nio | 50 | 50 / 0 | 1151.8 | 2.71 / 3.97 / 4.63 | 20.0 | 26.8 / 110.2 | 2 / 0 | 0 / 0 |
| platform | 100 | 100 / 0 | 2272.3 | 6.50 / 24.60 / 25.12 | 43.5 | 43.6 / 137.5 | 103 / 0 | 0 / 0 |
| virtual | 100 | 100 / 0 | 2293.4 | 10.39 / 23.96 / 25.05 | 42.7 | 44.5 / 134.7 | 3 / 100 | 0 / 0 |
| nio | 100 | 100 / 0 | 2256.4 | 3.79 / 6.07 / 7.44 | 26.3 | 39.4 / 127.6 | 2 / 0 | 0 / 0 |
| platform | 500 | 500 / 0 | 11462.4 | 13.74 / 23.29 / 24.88 | 133.4 | 59.4 / 204.6 | 503 / 0 | 0 / 0 |
| virtual | 500 | 500 / 0 | 11371.4 | 13.26 / 23.77 / 24.99 | 110.4 | 57.7 / 154.6 | 3 / 500 | 0 / 0 |
| nio | 500 | 500 / 0 | 11415.8 | 15.55 / 21.71 / 23.52 | 48.2 | 45.8 / 152.3 | 2 / 0 | 0 / 0 |

## الاستنتاجات والقيود

نجحت الاتصالات المطلوبة في الأحمال الأربعة لكل نموذج، دون failed attempts أو measurement disconnections أو protocol errors في النتائج النهائية. استطاع الجهاز تشغيل500 اتصال Platform؛ لذلك لا يوجد حمل مطلوب محجوب بسبب نقص الموارد.

في حمل500، حققت النماذج نحو11.4k رسالة/ثانية تحت معدل إرسال محدد. لا تعني تقارب القيم تساوي maximum capacity؛ التجربة ليست saturation benchmark. Platform استخدم503 application platform threads مقابل3 +500 virtual connection tasks في Virtual، و2 application platform threads في NIO. انعكس ذلك على RSS وCPU في هذا التشغيل، لكن الذاكرة المقاسة تتضمن أثر JVM والـsampling وليست تكلفة socket مجردة.

في500 جهاز كان CPU المقاس نحو133% لنموذج Platform و110% لـVirtual و48% لـNIO من نواة واحدة. p95 للأوامر كان نحو23.3/23.8/21.7ms على التوالي. لا يثبت هذا أن NIO أسرع في كل workload: p50 عند500 ليس أقل من النموذجين الآخرين. تؤثر25ms read polling في blocking handlers، و20ms polling في المحاكي، وجدولة الجهاز وGC وتزامن موجات الأوامر.

القياس run واحدة قصيرة، بلا confidence intervals أو ترتيب عشوائي أو ضبط CPU affinity، والجهاز يشغل desktop وخدمات أخرى. تكلفة أخذ thread dumps للعينات تزيد مع عدد platform threads. لم تختبر أحمالاً أعلى من500 ولا soak طويل أو شبكة بعيدة أو TLS. نفّذ تكرارات أطول وبترتيب مختلف قبل أي تعميم هندسي. يظل Platform أبسط نموذج لفهم blocking I/O، وVirtual يخفض عدد OS handler threads مع نفس منطق socket، وNIO يحتاج إدارة buffers/interestOps أكثر تفصيلاً.

## نتيجة أولية كشفت bug ثم أُصلحت

احتُفظ بالقياسات الأولية في [benchmark-before-timeout-fix.jsonl](benchmark-before-timeout-fix.jsonl). في Platform500 ظهر reconnect واحد وFRAME_TIMEOUT واحد. كشف التحقيق أن monitor كان يفحص volatile timestamp ثم يعيد قراءته بعد أن صفّره handler عند اكتمال frame؛ كان الفرق مع الصفر يبدو كمهلة هائلة.

الإصلاح يأخذ snapshot محلياً من timestamp مرة واحدة لكل فحص، وينطبق على read-frame وwrite deadlines. أضيف `DeadlineRaceTest` يحاكي50000 frame و50000 timeout scan متزامنة، وأُعيد `mvn clean verify` وbenchmark matrix كاملة. الجدول أعلاه من البناء المصحح فقط، والملف الأولي محفوظ كدليل على العطل وليس جزءاً من المقارنة النهائية. كذلك تأخرت عملية shutdown إلى أن يلتقط الأب النتائج كي لا يُعد إغلاق الخادم نفسه كفشل حمل.
