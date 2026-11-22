# التحقق من تحدي STATS

اختبارات TCP فعلية على اللابين 02 و03، مع الحفاظ على Frame.java دون تعديل.

| السيرفر | أول STATS | ثاني عميل دون إغلاق الأول | RST وانخفاض active | عدم ضياع تحديثات | CLI تفاعلي |
|---|---|---|---|---|---|
| ConcurrentKvServer | active:1,total:1 | active:2,total:2 | PASS | PASS (480 requests) | PASS |
| LiveMetricsKvServer | active:1,total:1 | active:2,total:2 | PASS | PASS (480 requests) | PASS |

نجحت أيضاً حالات رفض STATS بحمولة غير فارغة، واستبعاد الأوامر غير الصالحة من total، والطول غير المقبول والإطار المقطوع، وعدم احتساب sockets المنتظرة ضمن active، وإعادة active بعد EOF والإغلاق الطبيعي. تم فحص مهلة القراءة في السيرفرين.
كل STATS صالح يحتسب نفسه ضمن total قبل بناء الرد؛ GET/DEL لمفتاح غائب طلبان صالحان.
