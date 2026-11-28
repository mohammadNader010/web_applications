# عرض عملي للمقرر (نحو 7 دقائق)

1. من `network-monitoring-gateway` نفّذ `mvn clean verify`. اعرض نجاح reactor ونتائج JUnit في `common/target/surefire-reports` و`performance-tests/target/surefire-reports`.
2. شغّل `./scripts/gateway.sh platform --port 7100`. في terminal آخر شغّل `./scripts/simulator.sh --devices 10 --duration-ms 120000 --fault-after-ms 15000 --seed 42`.
3. جرّب `devices` و`device NODE-001` و`metrics NODE-001` و`alerts` و`stats`. وضح أن القيم محاكاة وأن لكل جهاز socket مستقلة.
4. نفّذ `send NODE-001 GET_STATUS` ثم `commands` بعد لحظة. اشرح commandId ومطابقة ACK.
5. نفّذ `send NODE-001 RESTART_SIMULATION` ثم اعرض `commands` و`stats`. سيرتفع accepted بعد reconnect. لا يعاد تشغيل الحاسوب أو JVM.
6. بعد15 ثانية تقريباً من أول اتصال، fault scenario يقطع كل جهاز مرة واحدة ثم يعيد اتصاله. اعرض alerts وارتفاع disconnected. لإظهار OFFLINE مستقلاً عن DISCONNECTED، أعد تشغيل الخادم بمهلة `--heartbeat-timeout-ms 300` والمحاكي بـ`--heartbeat-ms 1500` وراقب `devices offline` بين heartbeats.
7. أوقف المحاكي بـCtrl+C والخادم بـ`quit`. كرر العرض المختصر مع `virtual` ثم `nio` لإثبات نفس CLI والبروتوكول. اشرح أن NIO لا يخصص thread لكل socket ويحتفظ بالـpending ByteBuffers.
8. اعرض `docs/PERFORMANCE.md` وملف JSONL، ثم نفّذ benchmark قصيراً إن توفر وقت: `./scripts/benchmark.sh --counts 10 --warmup-seconds 1 --seconds 3 --output /tmp/gateway-demo.jsonl`. شغّل variants بالتتابع، واشرح أن المقارنة محلية قصيرة وليست قاعدة عامة.

للإجابة عن partial frames: افتح `ProtocolTest` واختبار `fragmentedCoalescedLargeAndIncompleteFrames`. ولـpartial writes: افتح `slowReaderBackpressurePreservesQueuedFrames`، الذي يضيق socket buffers ويؤكد حدوث partial writes فعلياً في NIO.
