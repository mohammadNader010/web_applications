# نتائج تحدي Session 3 الفعلية

UTC: 2026-11-16T06:45:08.856720+00:00

البيئة: Linux وJDK 21، والاتصال localhost:6000. قياس زمن BUSY يشمل فتح TCP وإرسال الطلب وقراءة الرد، ولا يشمل بدء عملية JVM. لم يُستخدم التقاط حزم؛ وصول EOF بعد الرد تحقق من الإغلاق الطبيعي كما يراه العميل.

```text
openjdk version "21.0.12.1" 2026-08-18
OpenJDK Runtime Environment (build 21.0.12.1+1)
OpenJDK 64-Bit Server VM (build 21.0.12.1+1, mixed mode, sharing)

PASS: normal SET/GET/DEL/STATS, UTF-8, requestId and validation unchanged

[ADMISSION] attempts=300 accepted=50 rejected(BUSY)= 250 failed=0

PASS: 50/50 overflow requests received exact BUSY payload and matching id, then EOF; no reset

BUSY connect+request+response latency (50 samples): min=1.070 ms, median=1.408 ms, max=2.179 ms; under 5 ms=50/50

PASS: fragmented 64 KiB overflow frame fully read before BUSY and normal EOF

PASS: existing KvClient displays BUSY correctly

PASS: silent admitted client closed after read timeout (15.00 s)

[ADMISSION] attempts=300 accepted=50 rejected(BUSY)= 250 failed=0

PASS: all 50 permits available again after disconnect, invalid length, truncated frame and timeout

PASS: graceful shutdown closes remaining client without forced process kill

All challenge functional checks passed. The 5 ms target is reported from measurements, not guaranteed.
```
