# البنية والتزامن

## نظام واحد وثلاثة transports

```mermaid
flowchart LR
    S[Device Simulator] -->|TCP framed JSON| P[Platform Threads]
    S -->|TCP framed JSON| V[Virtual Threads]
    S -->|TCP framed JSON| N[NIO Selector]
    P --> D[Shared DeviceService]
    V --> D
    N --> D
    D --> R[Registry and metrics]
    D --> A[Alerts and commands]
    C[Shared management CLI] --> D
```

يمثل الرسم ثلاثة خيارات تشغيل مستقلة، وليس ثلاثة خوادم على المنفذ نفسه. `Protocol` مسؤول عن JSON/framing، و`DeviceService` عن جميع القواعد. يستعمل Platform وVirtual الصنف نفسه `BlockingGateway` مع اختلاف executor فقط. غلافا main منفصلان لتوضيح الوحدات وتسليم كل variant بشكل مستقل.

## Platform Threads

`ServerSocket` وacceptor platform thread. عند قبول socket يضاف Session ويقدم handler task إلى `newCachedThreadPool` باستخدام platform thread factory. هذا ليس fixed pool: **handler واحد وplatform thread واحد لكل اتصال مشغول**. monitor واحد للمهل وmanagement على main.

يستعمل handler `Socket` بقراءة blocking و`SO_TIMEOUT=25ms` كي يفرغ mailbox الأوامر دون تخصيص writer thread ثانٍ لكل جهاز. يحفظ decoder حالة frame بين timeouts. يمكن أن تضيف هذه الاستراتيجية نحو 25ms إلى انتظار command عند جهاز صامت؛ القياس يضم ذلك. الكتابة blocking وتُغلق socket من monitor إذا تجاوزت مهلة I/O. socket.close يوقظ قراءة/كتابة معلقة. لا تُنفذ الكتابة داخل قفل خدمة الأجهزة.

## Virtual Threads

نفس handler تماماً و`Executors.newVirtualThreadPerTaskExecutor()`. لكل اتصال virtual task؛ عمليات الشبكة blocking تسمح للـJVM بتعليق virtual thread بدلاً من الاحتفاظ بـOS thread لكل socket. acceptor وmonitor وconsole تظل platform threads. لا يستعمل handler platform worker pool. المقارنة لا تفترض تفوقاً مسبقاً.

## NIO

`ServerSocketChannel` و`SocketChannel` غير حاجبة، وSelector واحد وevent-loop platform thread واحد لجميع device I/O. لكل اتصال: header/payload decoder، read buffer 8192، mailbox bounded، pending output ByteBuffer وSelectionKey.

```mermaid
stateDiagram-v2
    [*] --> ReadingHeader
    ReadingHeader --> ReadingPayload: valid length
    ReadingPayload --> Dispatch: full payload
    Dispatch --> ReadingHeader: more frames
    Dispatch --> PendingWrite: queued reply or command
    PendingWrite --> PendingWrite: partial write
    PendingWrite --> ReadingHeader: drained and still open
    ReadingHeader --> Closing: invalid length or timeout
    ReadingPayload --> Closing: invalid JSON or incomplete EOF
    Closing --> Closed: output drained or deadline
    Closed --> [*]
```

`OP_READ` يُزال أثناء closing. `OP_WRITE` يضاف فقط عند وجود output ويزال بعد تفريغ الطابور. `write` لا تفترض إرسال buffer كامل. قبول الاتصالات محدود بـ64 لكل readiness، والقراءة بـ16 buffers والكتابة بـ256KiB لكل event لتقليل starvation. لا توجد sleeps أو console reads أو file I/O أو انتظار blocking داخل loop.

Console يدرج frames في `ArrayBlockingQueue` عبر `offer` غير منتظر وينادي `selector.wakeup()`؛ الحلقة وحدها تغير interestOps وتكتب. `ConcurrentLinkedQueue` يرحّل طلبات close من threads خارج الحلقة؛ ثم wakeup. التحقق من القواعد قصير ومشترك ومحمّي بـsynchronized؛ لذلك قد يحدث تنافس قصير على monitor مع CLI، ولا توجد عمليات شبكة حاجبة تحته. مسح المهل يجري داخل loop كل نحو20ms.

## حالات الجهاز والملكية

```mermaid
stateDiagram-v2
    [*] --> REGISTERING: TCP accepted
    REGISTERING --> ONLINE: valid REGISTER and queued ACK
    REGISTERING --> Closed: invalid registration or deadline
    ONLINE --> OFFLINE: heartbeat timeout
    OFFLINE --> ONLINE: valid HEARTBEAT
    ONLINE --> DISCONNECTED: explicit close or I/O failure
    OFFLINE --> DISCONNECTED: socket closed
    DISCONNECTED --> ONLINE: new registration on new socket
```

REGISTERING حالة Session قبل إنشاء DeviceInfo. OFFLINE يعني socket ما زالت موجودة، ولا يسمح بإرسال command لها أو سرقة ID. METRIC لا ينعش heartbeat. `lastHeartbeatEpochMs` وقت الاستلام على الخادم، ومدة heartbeat تستخدم `System.nanoTime` لتجنب قفزات الساعة. timestamp الوارد advisory ولا يتحكم في المهل.

السجل يربط ID بمرجع Session الحالي. كل رسالة وتحرير يتحقق من ملكية session؛ اتصال قديم لا يحدث بيانات اتصال جديد. close idempotent باستخدام AtomicBoolean؛ active ينقص مرة واحدة، وdisconnected يعدّ فقط جلسات سبق تسجيلها. يحفظ السجل آخر metrics بعد الانقطاع، وتبدأ metrics فارغة عند التسجيل الجديد. التاريخ غير دائم ويزول بإعادة تشغيل Gateway.

## الحدود والموارد

Frame حتى65536 bytes، وطابور256 frame لكل اتصال؛ overflow يؤدي إلى إغلاق الاتصال بعد محاولة تفريغ الموجود أو انتهاء المهلة. alerts آخر1000؛ command history آخر1000 مع عدم حذف pending، وحد أقصى1000 pending؛ ack latency samples آخر10000 وتفرغها أداة القياس. registry حتى10000 IDs معروفة بما فيها DISCONNECTED. عدد sockets المتزامنة عملياً مقيد بموارد النظام، ولا يوجد ادعاء بتحمل عدد غير محدود.

الحالة المشتركة داخل DeviceService محمية بقفل واحد لتبسيط atomic transitions. views وrecords immutable؛ sessions مجموعة concurrent؛ counters LongAdder. قراءة snapshot أثناء العمل ليست atomic عبر جميع counters، ولذلك اختبارات المطابقة تنتظر اكتمال النشاط قبل assert. CLI لا يجري network writes مباشرة. عند shutdown يغلق listening socket، ثم جميع sessions، ثم executor/monitor أو selector، وينتظر إنهاء threads بمهلة محدودة.
