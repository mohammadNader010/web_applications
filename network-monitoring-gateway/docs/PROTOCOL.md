# بروتوكول TCP المشترك

## Framing

```text
+-----------------------------+-------------------------------+
| length: 4 bytes, big-endian | UTF-8 JSON object: length bytes |
+-----------------------------+-------------------------------+
```

الطول signed Java int لكن القيم المسموحة **1..65536** فقط. لا يتضمن الأربع bytes. يُتحقق منه قبل تخصيص payload. JSON object واحد فقط؛ UTF-8 غير صالح، duplicate keys، trailing JSON، arrays وnull مرفوضة. طول النص يقاس بـJava String.length، وحد frame بالـbytes. حقول extension غير المعروفة مسموحة ضمن الحد؛ لا تؤثر في business rules. لا توجد newline delimiter.

`Protocol.Decoder` مشترك بين transports الثلاثة والمحاكي. يحتفظ بموضع header وpayload؛ يدعم fragmentation وcoalescing وpayload أكبر من read buffer. `Protocol.read/write` مساعدان blocking يستعملان framing ذاته، للـhandshake والاختبارات.

## الحقول والرسائل

كل رسائل الأجهزة تتطلب `type` و`deviceId`. ID نص يطابق `[A-Za-z0-9][A-Za-z0-9_-]{0,63}`. النصوص المطلوبة غير فارغة. الأرقام لا تقبل numeric strings. `bytes*` وtimestamp أعداد integer ضمن0..Long.MAX_VALUE، وCPU/memory أعداد finite ضمن0..100.

| النوع | الاتجاه | حقول إضافية مطلوبة | حقول اختيارية / دلالة الرد |
|---|---|---|---|
| REGISTER | Device→Gateway | `deviceName`: نص1..128 | أول رسالة فقط؛ ACK عند النجاح |
| REGISTER_ACK | Gateway→Device | `deviceId`, `status=SUCCESS` | تسجيل ناجح |
| HEARTBEAT | Device→Gateway | `timestamp`: epoch seconds غير سالب | تحديث heartbeat محلياً؛ بلا رد |
| METRIC | Device→Gateway | `cpuUsage`, `memoryUsage`, `bytesReceived`, `bytesSent` | أحدث snapshot فقط؛ بلا رد |
| ALERT | Device→Gateway | `severity`: INFO/WARNING/CRITICAL، `message`: نص1..2048 | يحتفظ Gateway بآخر1000 تنبيه |
| COMMAND | Gateway→Device | `commandId`: CMD-UUID، `command`: GET_STATUS/RESTART_SIMULATION | طلب إلى اتصال ONLINE محدد |
| ACK | Device→Gateway | `commandId`: نص1..64، `status`: SUCCESS/FAILED | `detail`: نص1..2048 إن وجد |
| DISCONNECT | Device→Gateway | لا شيء إضافي | إغلاق صريح، دون رد؛ انتظار EOF |
| ERROR | Gateway→Device | `code`, `message` | `deviceId` فقط إن تم التسجيل؛ ثم إغلاق |

ACK يتطابق مع command pending للجهاز وعلى session المالكة. unknown/duplicate/late ACK مرفوض. PENDING تنتهي إلى SUCCESS أو FAILED أو TIMEOUT أو DISCONNECTED؛ تظهر عبر `commands` في CLI. المهل تستخدم وقت الخادم. الرسائل التالية للتسجيل يجب أن تحمل ID نفسها. REGISTER متكرر أو ID متصل مسبقاً مرفوض. يجوز تسجيل ID انقطعت، ويبدأ snapshot جديداً. لا يسمح بإرسال REGISTER_ACK أو COMMAND أو ERROR من جهاز.

## أمثلة JSON

كل سطر أدناه payload مستقل يحتاج length prefix عند النقل:

```json
{"type":"REGISTER","deviceId":"NODE-001","deviceName":"Production Server"}
{"type":"REGISTER_ACK","deviceId":"NODE-001","status":"SUCCESS"}
{"type":"HEARTBEAT","deviceId":"NODE-001","timestamp":1794000000}
{"type":"METRIC","deviceId":"NODE-001","cpuUsage":67.5,"memoryUsage":72.1,"bytesReceived":102400,"bytesSent":51200}
{"type":"ALERT","deviceId":"NODE-001","severity":"WARNING","message":"High simulated CPU"}
{"type":"COMMAND","deviceId":"NODE-001","commandId":"CMD-1001","command":"GET_STATUS"}
{"type":"ACK","deviceId":"NODE-001","commandId":"CMD-1001","status":"SUCCESS","detail":"ONLINE simulated cpu=67.5 memory=72.1"}
{"type":"COMMAND","deviceId":"NODE-001","commandId":"CMD-1002","command":"RESTART_SIMULATION"}
{"type":"ACK","deviceId":"NODE-001","commandId":"CMD-1002","status":"SUCCESS","detail":"Simulated restart; reconnect after backoff"}
{"type":"DISCONNECT","deviceId":"NODE-001"}
{"type":"ERROR","code":"INVALID_MESSAGE","message":"Invalid protocol message; connection closing"}
```

CMD-1001 هنا مثال مبسط مطابق للتكليف؛ Gateway الفعلي يولد UUID. GET_STATUS يرد بتفاصيل تشمل CPU والذاكرة وعدادي bytes. restart يرد أولاً ثم يقطع الاتصال صراحة ويصفّر counters ويعيد التسجيل بعد backoff؛ لا ينفذ عمليات نظام.

## الأخطاء والمهل

- `INVALID_FRAME`: طول غير صالح؛ لا نخصص payload ولا نحاول resynchronize stream.
- `INVALID_MESSAGE`: JSON/UTF-8/schema/type/ownership غير صالح.
- `INCOMPLETE_FRAME`: EOF أثناء header أو payload؛ محاولة ERROR إذا سمح half-close بذلك.
- `FRAME_TIMEOUT`: إطار بقي غير مكتمل بعد `io-timeout-ms`، حتى لو كان يرسل bytes ببطء.

يرسل الخادم ERROR واحدة best-effort ثم يغلق بعد تفريغ output. إذا تعذر الإرسال أو امتلأ mailbox أو انتهت مهلة الكتابة يغلق socket؛ لا يضمن TCP وصول ERROR عند reset. مهلة التسجيل تغلق الاتصال الصامت، دون protocol error ما لم يوجد frame غير مكتمل. I/O reset ليس خطأ schema. inactivity ينتج OFFLINE وalert دون قطع socket.

## تعريف counters

| counter | الدلالة |
|---|---|
| accepted | عدد sockets المقبولة والمهيأة منذ بدء Gateway، بما فيها غير المسجلة |
| active | sockets الحالية بما فيها REGISTERING وOFFLINE، وحتى انتهاء closing |
| received | frames كاملة عولجت؛ يشمل JSON/schema غير صالح؛ لا يشمل invalid length أو partial frame ولا frames مهملة بعد closing |
| sent | frames كاملة سلّمت إلى socket output، وليس عدد queue inserts أو إثبات معالجة الجهاز لها |
| disconnected | عدد الجلسات المسجلة التي أغلقت، بما فيها protocol error وshutdown؛ إعادة الاتصال قد تعدّ ID نفسها مرة أخرى |
| errors | أخطاء protocol المكتشفة؛ مرة واحدة لكل جلسة مخالفة، ولا يشمل EOF سليماً أو transport reset |

الإحصاءات تراكمية داخل العملية. snapshots أثناء مرور رسائل متزامنة تقريبية عبر الحقول؛ بعد استقرار النشاط تكون الأعداد قابلة للمطابقة الدقيقة.
