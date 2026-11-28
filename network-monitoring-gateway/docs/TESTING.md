# الاختبارات وتتبع المتطلبات

## إعادة التنفيذ

من `network-monitoring-gateway`:

```bash
export JAVA_HOME=/usr/lib/jvm/java-21-openjdk
export PATH="$JAVA_HOME/bin:$PATH"
mvn clean verify
python3 scripts/smoke.py
```

Java21 هو المستخدم في التحقق المسجل؛ `release=21` في parent POM. Surefire يشغّل JUnit5 تلقائياً، وتقارير XML وTXT داخل `common/target/surefire-reports/` و`performance-tests/target/surefire-reports/`. لا تحتاج اختبارات الشبكة إلى خدمة شغالة أو تدخل يدوي: تستعمل TCP loopback ومنافذ0 ديناميكية وتغلق جميع الموارد عبر try-with-resources. اختبارات conformance نفسها parameterized على platform/virtual/nio، ولا يوجد variant مستثنى.

## تتبع FR

| المتطلب | التنفيذ | أدلة الاختبار | الحالة |
|---|---|---|---|
| FR-01 Registration | DeviceService، Session ownership | valid/invalid registration، duplicate ID، missing name، repeated REGISTER، stale owner | منفذ ومختبر للثلاثة |
| FR-02 Heartbeat | monotonic timeout، OFFLINE ثم ONLINE | heartbeat/revival، inactivity مع بقاء socket، اختبار domain deterministic | منفذ ومختبر للثلاثة |
| FR-03 Metrics | immutable latest Metrics مع range/type validation | CPU>100، memory<0، numeric string، fractional/negative counters؛ snapshot الصحيح لا يتغير بعد رفض خاطئ | منفذ ومختبر للثلاثة |
| FR-04 Alerts | simulator thresholds/connectivity + bounded history | actual simulator مع thresholds=0، تحقق CPU/memory/connectivity alerts، history bound | منفذ ومختبر للثلاثة |
| FR-05 Commands | correlated IDs، GET_STATUS، restart، ACK deadlines | actual simulator ينفذ الأمرين، ACK SUCCESS، unknown/late ACK، TIMEOUT، DISCONNECTED، latency drain | منفذ ومختبر للثلاثة |
| FR-06 Connections | registration/frame/write deadlines، idempotent cleanup | explicit/abrupt close، reconnect، shutdown، port reuse، threads termination، malformed frames | منفذ ومختبر للثلاثة |
| FR-07 Multiple devices | independent connections + configurable simulator | 50 clients concurrently في كل variant؛ benchmark10/50/100/500 | منفذ ومختبر للثلاثة |
| FR-08 Statistics | مشتركة LongAdder counters وCLI | exact counters بعد دورة register/metrics/alerts/commands/disconnect، أخطاء registration/length | منفذ ومختبر للثلاثة |

## مجموعات الاختبار

- `ProtocolTest`: 3 اختبارات؛ header/payload byte-by-byte، coalescing، UTF-8 عربي كبير، incomplete EOF، invalid/oversized lengths قبل allocation، strict JSON وUTF-8.
- `DeadlineRaceTest`: اختبار إضافي يكرر50000 frame مع50000 deadline scan متزامنة لمنع رجوع سباق timestamp المكتشف تحت500 جهاز.
- `DeviceServiceTest`: 4 اختبارات؛ stale session لا تؤثر في البديلة، cleanup idempotent، heartbeat/command timeout دون انتظار حقيقي، bounded alerts/commands/output queue، config validation.
- `ConformanceTest`: 9 سيناريوهات ×3 implementations =27 حالة TCP فعلية. تتضمن السيناريوهات loops إضافية لرسائل غير صالحة وأطوال متعددة؛ ليست27 packet فقط.
- `scripts/smoke.py`: تشغيل JAR wrappers من `/tmp` لكل variant مع3 أجهزة، فحص stats وCLI وquit. منفصل عن Maven لأنه يتطلب packaged shaded JARs التي تُنتج بعد test phase.

اختبار slow reader يضبط send/receive buffers إلى1024 ويرسل250 command ثم يقرأها جميعاً بالترتيب ويعيد ACK. في NIO يؤكد counter داخلي حدوث partial writes فعلياً، وليس مجرد إرسال payload صغير وافتراض backpressure. يبقى mailbox bounded256 ولا تُسقط frames. اختبار unit منفصل يؤكد overflow والإغلاق عند تجاوز السعة.

الانتظار الشبكي يستخدم condition polling بمهلة5s وinterval5ms بدلاً من افتراض أن حدثاً يتم بعد sleep ثابت. اختبارات TIMEOUT الشبكية تستخدم مهلاً قصيرة قابلة للتكرار، واختبار domain يستدعي tick بوقت monotonic افتراضي لتأكيد transition دون sleep. مهلة socket5s تمنع انتظار read غير محدود.

## النتيجة المسجلة

النتيجة النهائية موثقة في `verification-summary.txt`، وملفات `target` قابلة للتوليد مجدداً وغير مخزنة في Git. لا توجد اختبارات disabled أو skipped. أُجري أيضاً `git diff --check` والتحقق أن diff من main محصور في `network-monitoring-gateway/`.

## حدود التحقق

الاختبارات لا تحاكي فقدان طاقة kernel أو كل فروق أنظمة التشغيل. backpressure واختبارات القياس موثقة على Linux. انتهاء مهلة الكتابة يطبق عبر إغلاق socket من monitor/loop؛ إثبات partial writes واكتمال frames مختبر، لكن لا توجد محاولة لملء كل buffers في جميع قيم TCP autotuning الممكنة. لا توجد استمرارية قاعدة بيانات أو network encryption ضمن نطاق التكليف.
