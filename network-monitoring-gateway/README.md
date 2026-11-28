# P1 — Network Monitoring Gateway

مشروع الفصل لمادة Network Applications: محاكي أجهزة متعدد الاتصالات وGateway بثلاثة نماذج متكافئة: **Platform Threads، Virtual Threads، Java NIO**. كل القيم المرسلة بيانات مولدة للمحاكاة وليست قياسات عتاد حقيقية. جميع الاتصالات TCP حقيقية، دون Spring أو قاعدة بيانات.

## مرجع التكليف

قُرئت الصفحات الست من `P1_Network_Monitoring_Gateway.pdf` الموجود محلياً في Downloads/Telegram Desktop. صفحة 1 غلاف، وصفحات 2–6 تتضمن المواصفات. بصمة SHA-256:

```text
16b20f24fc0529352327ae6f0c0f054a14cc353f7ad88f80774adba0831fef1f
```

لم تُضف نسخة من ملف الجامعة إلى Git. المنفذ الافتراضي **7100** لتجنب مختبرات 6000 السابقة.

## الوحدات

```text
network-monitoring-gateway/
├── pom.xml                       # Maven reactor، release 21
├── common/                       # framing، protocol، domain، statistics، CLI، blocking transport
├── device-simulator/             # أجهزة متزامنة + أعطال وإعادة اتصال
├── gateway-platform-threads/     # ServerSocket + cached platform executor
├── gateway-virtual-threads/      # ServerSocket + virtual-thread-per-task executor
├── gateway-nio/                  # Selector + non-blocking channels
├── performance-tests/           # black-box conformance + isolated-JVM benchmark
├── scripts/                      # أوامر قابلة للتنفيذ من أي directory
└── docs/                         # الشرح ونتائج الاختبارات والأداء
```

## المتطلبات والبناء

JDK **21 أو أحدث** وMaven **3.9+**، وBash للسكربتات، وPython 3 لإنشاء جدول المقارنة فقط. يحتاج البناء الأول إلى تنزيل Jackson وJUnit وMaven plugins. إنتاج ملفات JAR مستقلة عبر Maven Shade، مع بقاء JAR عادي لكل module للاختبارات.

من جذر هذا المشروع:

```bash
# اختياري: اختيار Java 21 على الجهاز الذي نُفذ عليه المشروع
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export PATH="$JAVA_HOME/bin:$PATH"
mvn clean verify
# أو:
./scripts/build.sh
```

## تشغيل الخوادم

شغّل واحداً في كل مرة على المنفذ نفسه، أو اختر منافذ مختلفة. من مجلد `network-monitoring-gateway`:

```bash
./scripts/gateway.sh platform --port 7100
./scripts/gateway.sh virtual --port 7100
./scripts/gateway.sh nio --port 7100
```

يمكن تشغيل JAR مباشرة، مثلاً:

```bash
java -jar gateway-nio/target/gateway-nio-1.0.0-all.jar --port 7100
```

كل الخوادم تقبل الخيارات نفسها:

| الخيار | الافتراضي | الوظيفة |
|---|---:|---|
| `--host` | `127.0.0.1` | عنوان الاستماع؛ استعمل `0.0.0.0` للوصول من جهاز آخر |
| `--port` | 7100 | منفذ TCP؛ 0 يختار منفذاً ديناميكياً |
| `--heartbeat-timeout-ms` | 5000 | غياب HEARTBEAT ينقل الجهاز إلى OFFLINE |
| `--command-timeout-ms` | 3000 | مهلة ACK |
| `--io-timeout-ms` | 5000 | مهلة التسجيل والإطار غير المكتمل والكتابة المتوقفة |
| `--send-buffer-bytes` | 0 | 0 لإعداد النظام؛ قيمة صغيرة لاختبار backpressure |
| `--no-console` | غير مفعل | خدمة دون stdin؛ أوقفها بـ SIGTERM أو Ctrl+C |

## تشغيل المحاكي

في terminal ثانٍ:

```bash
./scripts/simulator.sh --host 127.0.0.1 --port 7100 --devices 10 \
  --heartbeat-ms 1000 --metrics-ms 1000 --duration-ms 60000 --seed 42
```

| الخيار | الافتراضي | الوظيفة |
|---|---:|---|
| `--host`, `--port` | `127.0.0.1`, 7100 | عنوان Gateway |
| `--devices` | 10 | 1–10000؛ كل جهاز socket مستقلة وvirtual task |
| `--heartbeat-ms`, `--metrics-ms` | 1000، 1000 | الفترة بالميلي ثانية، الحد الأدنى 10 |
| `--duration-ms` | 60000 | مدة التشغيل تشمل reconnect/backoff |
| `--reconnect-ms` | 500 | backoff ثابت وقابل للضبط، الحد الأدنى 10 |
| `--seed` | 42 | يضبط توليد القيم لكل جهاز؛ توقيت الشبكة غير حتمي |
| `--fault-probability` | 0 | احتمال قطع الاتصال عند كل توليد metrics، من 0 إلى 1 |
| `--fault-after-ms` | 0 | 0 تعطيل؛ غير ذلك قطع واحد لكل جهاز بعد هذه الفترة من أول اتصال صالح |
| `--cpu-threshold`, `--memory-threshold` | 85، 85 | عتبات alerts من 0 إلى 100 |

الأسماء `NODE-001` … `NODE-N`. لا تشغّل محاكيين بهذه IDs على نفس Gateway. يولد المحاكي alerts للـCPU والذاكرة، وتنبيه اتصال بعد كل تسجيل؛ يسجل Gateway أيضاً فقد الاتصال وheartbeat timeout.

`GET_STATUS` يعيد ACK بتفاصيل المحاكاة. `RESTART_SIMULATION` يعيد ACK ثم DISCONNECT، يغلق socket، يصفر عدادات النقل، ينتظر backoff ويعيد التسجيل. لا يعيد تشغيل الجهاز الحقيقي أو JVM.

## واجهة الإدارة

في terminal الخادم:

```text
help
devices
devices online
devices offline
device NODE-001
metrics NODE-001
alerts
stats
send NODE-001 GET_STATUS
commands
send NODE-001 RESTART_SIMULATION
quit
```

`send` يعرض `CMD-<UUID>` فور إدراج الطلب، و`commands` يعرض PENDING ثم SUCCESS / FAILED / TIMEOUT / DISCONNECTED. `devices offline` يعرض OFFLINE وDISCONNECTED؛ `device` يوضح الفرق. لا يعيد METRIC أو HEARTBEAT ردّاً لكل رسالة.

مثال جلسة: بعد تشغيل 10 أجهزة، يعرض `stats` حقول `accepted`, `active`, `received`, `sent`, `disconnected`, `errors`. بعد RESTART يرتفع accepted عند إعادة الاتصال. القيم العددية تعتمد على زمن تنفيذ الأوامر؛ راجع ملفات النتائج الفعلية بدلاً من توقع counters ثابتة في العرض اليدوي.

## الاختبارات والأداء

```bash
./scripts/test.sh
./scripts/build.sh
python3 scripts/smoke.py
./scripts/benchmark.sh --counts 10,50,100,500 --warmup-seconds 2 --seconds 5
python3 scripts/benchmark-table.py docs/benchmark-results.jsonl
# لتجربة أطول: غيّر مسار output لحفظ النتائج المرفقة
./scripts/benchmark.sh --counts 100,500,1000 --warmup-seconds 10 --seconds 30 \
  --output docs/benchmark-local.jsonl
```

النتائج الأصلية وقيود القياس في [PERFORMANCE](docs/PERFORMANCE.md)، وتتبع FR-01…FR-08 في [TESTING](docs/TESTING.md).

## الإيقاف واستكشاف الأخطاء

`quit` أو EOF ينهي Gateway مع تحرير sockets وthreads. في `--no-console` استخدم Ctrl+C، أو `kill -TERM PID` للعملية التي شغلتها؛ shutdown hook يحرر الموارد. المحاكي يرسل DISCONNECT عند انتهاء المدة؛ Ctrl+C يغلق sockets لإيقاف فوري وقد يظهر كانقطاع غير متوقع عند Gateway. أوقف المحاكي أولاً إذا أردت إبقاء حالة آخر اتصال واضحة.

- `Address already in use`: أوقف الخادم السابق أو اختر `--port 7200` في الطرفين.
- `Connection refused`: تحقق من عنوان الخادم والمنفذ وتشغيله.
- `Device ID already connected`: لا تكرر IDs؛ إعادة التسجيل مسموحة بعد انتهاء الاتصال القديم، وليس أثناء OFFLINE مع بقاء socket.
- `UnsupportedClassVersionError` أو فشل compilation: تحقق من `java -version` و`mvn -version` و`JAVA_HOME`.
- ارتفاع protocol errors: راجع [PROTOCOL](docs/PROTOCOL.md). كل خطأ بروتوكول يغلق الاتصال بعد محاولة ERROR.
- ظهور OFFLINE متكرر: يجب أن تكون `heartbeat-timeout-ms` أكبر من `heartbeat-ms` مع هامش للتأخير.
- غياب JAR: أكمل `mvn clean verify` قبل سكربتات التشغيل.
- على Windows استعمل أوامر `java -jar` و`mvn` مباشرة بدلاً من Bash.

[البنية](docs/ARCHITECTURE.md) · [البروتوكول](docs/PROTOCOL.md) · [عرض عملي للمقرر](docs/DEMO.md)
