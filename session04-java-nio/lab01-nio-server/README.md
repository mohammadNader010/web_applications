# Lab 01 — NIO KV Server

سيرفر TCP بـ`ServerSocketChannel` و`Selector` واحد. الخيط `main` يقبل العملاء ويقرأ الأسطر وينفذ أوامر `HashMap` ويكتب الردود. لكل `SelectionKey` حالة مستقلة تحفظ bytes غير المكتملة وbytes الرد التي لم تُرسل بعد. التفاصيل النظرية وحدود السطر موضحة في [دليل Session 04](../README.md).

## الملفات

| الملف | المسؤولية |
| --- | --- |
| `NioKvServer.java` | accept/read/write handlers، line parsing، SET/GET/SLOW/SLOW_ASYNC، cleanup |
| `NioClient.java` | blocking interactive client، UTF-8، RTT لكل طلب، QUIT |
| `NioLoadTest.java` | virtual thread لكل عميل تجريبي، SET ثم GET مع validation، ثم hold مشترك |

لا نستخدم `Frame.java`؛ لا ترسل binary clients القديمة إلى هذا السيرفر.

## البناء والتشغيل

كل الأوامر من جذر المستودع، باستخدام JDK 21:

```bash
./scripts/build_session04.sh
java -cp session04-java-nio/lab01-nio-server/build NioKvServer
```

طرفية أخرى:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioClient
```

جرّب:

```text
SET name=Ali
OK Stored
GET name
OK Ali
GET missing
NOT_FOUND
SET bad
ERROR Format: SET key=value
SLOW -1
ERROR SLOW duration must be non-negative
QUIT
```

العميل يضيف elapsed milliseconds للرد. `SLOW 3000` ينتج `OK Slept 3000 ms` بعد توقف الحلقة؛ هذا مطلوب لـLab 02.

## تجربة 50 عميلًا

```bash
java -cp session04-java-nio/lab01-nio-server/build NioLoadTest 50 60
```

المتوقع وظيفيًا `OK: 50 | FAILED: 0`. تُطبع المدة حتى أجاب الجميع ومتوسط connect+SET+GET، ثم تبقى الاتصالات الناجحة مفتوحة 60 ثانية. virtual threads هنا داخل **برنامج توليد العملاء**، وليست داخل السيرفر. كل run يكتب مفاتيح `user0` إلى `user49`؛ شغّل load tests بالتتابع لتسهيل المقارنة.

العناوين الاختيارية:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioKvServer 6001
java -cp session04-java-nio/lab01-nio-server/build NioClient localhost 6001
java -cp session04-java-nio/lab01-nio-server/build NioLoadTest 50 60 localhost 6001
```

## فحص Linux

أثناء hold، في طرفية ثالثة:

```bash
jcmd -l
ss -tn state established '( sport = :6000 )'
```

خذ PID الخاص بـ`NioKvServer` من `jcmd -l` ثم استبدل `SERVER_PID` به:

```bash
jcmd SERVER_PID Thread.print
ps -T -p SERVER_PID
```

يظهر `main` داخل `Selector.select()` عند الخمول، وتظهر logs القبول والإغلاق مع `[main]`. JVM لديها أيضًا GC/JIT وخيوط نظام؛ العدد الكلي في `ps` ليس عدد connection handlers. `BACKLOG=200` هو طابور accept في kernel، وليس سقفًا لعدد العملاء المقبولين.

التحقق التلقائي:

```bash
python3 scripts/verify_session04.py --quick
```

يفحص كذلك ردودًا كبيرة مع client لا يقرأ مؤقتًا لإجبار partial writes، ثم يتحقق أن جميع الردود محفوظة وأن عميلًا آخر ما زال يُخدم. يفك UTF-8 بعد LF فقط، ويغلق اتصال السطر الزائد بعد ERROR. EOF دون LF يسقط الجزء غير المكتمل.

## تحدي الجلسة

`SLOW_ASYNC 3000` يرد بـ`OK Slept 3000 ms (async)` بعد الانتظار على worker، بينما يواصل `main` خدمة بقية العملاء. تفاصيل التنفيذ والتجربة في [CHALLENGE.md](../CHALLENGE.md).
