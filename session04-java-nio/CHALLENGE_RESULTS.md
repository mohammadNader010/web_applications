# Session 04 — نتائج تحدي SLOW_ASYNC

التاريخ: 30 نوفمبر 2026. البيئة: Linux وOpenJDK 21.0.12.1، localhost، بناء بـ`--release 21`، دون مكتبات خارجية. نتائج تشغيل فعلية وليست ضمانًا للأداء.

## أوامر التحقق

```bash
export PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH
./scripts/build_session04.sh
python3 scripts/verify_session04.py --quick
python3 scripts/verify_session04.py
```

## نتائج الوضع السريع

```text
MEASURE: SLOW_ASYNC 3000 response=3000.607ms; max unrelated GET=0.305ms; main waits in Selector
--> 50 clients answered in 85.373 ms
--> OK: 50 | FAILED: 0
PASS: SLOW_ASYNC 5000 with 50 clients answering in under one second
PASS: concurrent async workers, disconnected client and subsequent server recovery
PASS: all Session 04 checks
```

- انتظار `SLOW_ASYNC 3000` جرى خارج `main`؛ أثبت `jcmd Thread.print` وجود workers وبقاء `main` داخل Selector. probe حقيقي أكمل 20 طلبًا دون علامة `FROZEN`، وطلبات GET الأخرى بقيت أقل من 500ms.
- أثناء `SLOW_ASYNC 5000` نجح 50/50 عميلًا وأجابوا خلال أقل من ثانية؛ القياس يستثني بدء JVM وhold ثانية واحدة.
- نجحت الصيغ غير الرقمية والمفقودة وoverflow والسالب والصفر، والطلبات المتتابعة مع عدة أوامر async، وUTF-8 المجزأ بعد async.
- نجحت أربعة طلبات async متزامنة، وإغلاق العميل بـRST أثناء انتظار worker ثم طلبات أخرى بعده.
- بقي `SLOW` حاجبًا؛ اختبارات baseline أثبتت التأخير والتعافي، وحدود الأسطر وFIN/RST و50 اتصالًا خاملًا وpartial writes حقيقية مع 12,000 رد كبير محفوظ بالترتيب.

## فحوص إضافية

نجح البناء بـ`javac --release 21 -Xlint:all` دون تحذيرات، وفحص Python بـ`py_compile` و`git diff --check`. نتائج baseline القديمة في `RESULTS.md` بقيت محفوظة.

## نتائج الوضع الكامل

نجح الوضع الكامل بعد آخر تعديل: 50 اتصالًا لمدة 60 ثانية، وprobe بـ200 طلب، و`SLOW 3000` و`SLOW 10000`، ثم كل فحوص التحدي المذكورة أعلاه.

```text
MEASURE: SLOW 3000: baseline GET=0.429ms; GET during block=2980.854ms; recovery GET=0.180ms
MEASURE: SLOW 10000: baseline GET=0.137ms; 50-client load incl. 1s hold during block=11330.953ms; recovery GET=0.199ms
MEASURE: SLOW_ASYNC 3000 response=3000.831ms; max unrelated GET=0.329ms; main waits in Selector
--> 50 clients answered in 82.796 ms
--> OK: 50 | FAILED: 0
PASS: all Session 04 checks
```

سطر 82.796ms خاص باختبار 50 عميلًا أثناء `SLOW_ASYNC 5000`. أُغلقت جميع عمليات التحقق واتصالاتها عند نهاية كل تشغيل.
