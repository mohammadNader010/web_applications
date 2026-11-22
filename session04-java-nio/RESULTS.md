# Session 04 — نتائج التشغيل الفعلية

التاريخ: 22 نوفمبر 2026. البيئة: Linux، OpenJDK 21.0.12.1، localhost؛ البناء بـ`javac --release 21`. هذه قياسات run واحد، وليست ضمانات أو قيمًا من الشرائح.

## الأوامر المنفذة

```bash
export PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH
./scripts/build_session04.sh
python3 scripts/verify_session04.py --quick
python3 scripts/verify_session04.py
```

نجح الوضع السريع ثم الوضع الكامل. الوضع الكامل شغّل `NioLoadTest 50 60`، و`LatencyProbe 200` بفاصل 200ms، وSLOW 3000 ثم SLOW 10000 مع `NioLoadTest 50 1`. أدوات Java شُغلت من Python على منفذ اختبار معزول بواسطة arguments الاختيارية، بنفس السلوك الافتراضي.

## مقتطف نتائج الوضع الكامل

```text
PASS: server startup on isolated port 53293
PASS: startup, SET/GET, validation, pipelining, fragmented UTF-8, line boundaries, FIN/RST, CLI and recovery
PASS: 50 simultaneous idle sockets; unrelated GET succeeds; jcmd shows main in Selector and no worker pool
PASS: server observed closure of 50 idle sockets; all application log events ran on main
PASS: real partial-write/backpressure path observed; 12000 large replies intact and ordered; another client remains responsive
--> 50 clients answered in 84.034 ms
--> OK: 50 | FAILED: 0
--> Mean connect+SET+GET: 55.710 ms
--> Holding connections for 60s ... count the server threads now!
PASS: virtual-thread load generator, 50 clients held for 60s
[PROBE] #001    0.142 ms OK alive
[PROBE] #003 2810.878 ms OK alive   <-- FROZEN: the event loop was blocked
[PROBE] #004 9800.595 ms OK alive   <-- FROZEN: the event loop was blocked
--> 50 clients answered in 9961.565 ms
--> OK: 50 | FAILED: 0
--> Mean connect+SET+GET: 9934.446 ms
--> Holding connections for 1s ... count the server threads now!
[PROBE] #200    0.285 ms OK alive
MEASURE: SLOW 3000: baseline GET=0.310ms; GET during block=2980.716ms; recovery GET=0.234ms
MEASURE: SLOW 10000: baseline GET=0.160ms; 50-client load incl. 1s hold during block=11332.524ms; recovery GET=0.208ms
PASS: real LatencyProbe, SLOW blocks unrelated GET/load, serial handlers and recovery
PASS: all Session 04 checks
```

## تفسير القياسات

- بدون blocking: أجاب 50 عميلًا خلال **84.034ms**؛ mean connect+SET+GET كان **55.710ms**. نجح الجميع وبقوا متصلين 60 ثانية.
- أثناء SLOW 3000: GET مستقل استغرق **2980.716ms**، مقابل baseline **0.310ms** وrecovery **0.234ms**.
- أثناء SLOW 10000: أجاب load بـ50 عميلًا خلال **9961.565ms**؛ نجح الجميع. قياس wall time حول تشغيل الأداة كان **11332.524ms** ويشمل بدء JVM وhold ثانية واحدة؛ ليس RTT لطلب واحد.
- probe لم يطلب SLOW، لكنه سجل **2810.878ms** و**9800.595ms**. عاد لاحقًا إلى أجزاء الميلي ثانية، وأتم 200 طلب.
- فحص `jcmd Thread.print` أثناء 50 اتصالًا خاملًا أظهر main داخل Selector، دون worker pool. logs التطبيق كلها على main.
- الاختبار أجبر مسار partial write فعليًا، ورصد `WRITE pending=`، ثم قرأ 12,000 رد بحجم يقارب 11.4MB دون فقد، بينما استجاب عميل آخر.

تختلف RTT تبعًا للحظة وصول GET أثناء sleep. لا تفرض الاختبارات سقفًا صارمًا لزمن baseline أو قيمًا مطابقة لهذه النتائج.

## Regression والتحقق النهائي

شُغلت بالتتابع على JDK 21، وجميعها نجحت:

| الفحص | النتيجة |
| --- | --- |
| `./scripts/build.sh` | PASS — بناء اللابات القديمة |
| `python3 scripts/verify.py` | PASS — protocol، STATS، counters، saturation، timeouts |
| `python3 scripts/verify_session3.py` | PASS — virtual threads، 200/2000 clients، pinning، capacity 100 |
| `python3 scripts/verify_session3_challenge.py` | PASS — capacity 50، BUSY، permit reuse، shutdown |
| تشغيل NioKvServer دون arguments على 6000 وإرسال GET | PASS |
| `javac --release 21 -Xlint:all` لكل ملفات Java الجديدة | PASS — بلا تحذيرات |
| `python3 -m py_compile scripts/verify_session04.py` | PASS |
| `bash -n scripts/build_session04.sh` | PASS |
| روابط Markdown المحلية و`git diff --check` | PASS |

حُفظت نسخ من ملفات النتائج القديمة قبل اختبارات الرجوع، ثم أعيد محتواها الأصلي بعد انتهاء السكربتات التي تعيد كتابتها. لم تدخل قياسات قديمة محدثة في commit Session 04. انتهت عمليات الاختبار؛ لا يوجد listener على 6000، ونجح bind مع SO_REUSEADDR. بقيت اتصالات TIME_WAIT مؤقتة من اختبارات TCP، وليست عمليات سيرفر متروكة.
