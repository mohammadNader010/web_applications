# Lab 02 — A REST API with Spring Data JPA and transactions

**Time:** 15 min · **Ports:** 8080 (node-A), 8081 (node-B)

The store is now a database table. `KvController` speaks JSON, `ApiErrorHandler` turns exceptions into status codes, `RequestLogInterceptor` logs every request, and `KvService` decides where each transaction starts and ends.

```
KvController ─► KvService (@Transactional) ─► JpaKvStore ─► KvEntryRepository ─► Hibernate ─► JDBC ─► H2
                                              InMemoryKvStore   (profile memory only)
```

| Request | Answer |
|---|---|
| `GET /kv?prefix=c` | 200, a JSON list |
| `GET /kv/{key}` | 200, or 404 problem |
| `PUT /kv/{key}` `{"value":"…"}` | 201 + `Location` (new), 200 (replaced) |
| `POST /kv/batch` `{"entries":[…]}` | 201, all entries or none |
| `DELETE /kv/{key}` | 204, or 404 |
| `GET /info` | node, profile, store, database, thread |

## Step 1 — JSON and status codes

Run **`Lab 02 - 1 KvServer node-A`**. In the log: `create table kv_entry …` and `HikariPool-1 - Start completed`.

```cmd
curl -i -X PUT http://localhost:8080/kv/city -H "Content-Type: application/json" -d "{\"value\":\"damascus\"}"
curl -i -X PUT http://localhost:8080/kv/city -H "Content-Type: application/json" -d "{\"value\":\"damascus\"}"
curl -i http://localhost:8080/kv/city
curl -i http://localhost:8080/kv/nothing
curl -i -X PUT http://localhost:8080/kv/city -H "Content-Type: application/json" -d "{}"
curl -i -X PUT http://localhost:8080/kv/city -H "Content-Type: application/json" -d "hello"
```

- The same PUT twice: which status each time? Is PUT idempotent here?
- Read the SQL in the console for the first and the second PUT. Why is there no `save()` call for the second one, but still an `UPDATE`?
- Which class wrote the 404 body? What is its `Content-Type`?

## Step 2 — It survives a restart

Restart node-A, then `curl http://localhost:8080/kv`. Open http://localhost:8080/h2-console (JDBC URL `jdbc:h2:file:./data/lab02-kv;AUTO_SERVER=TRUE`, user `sa`, no password) and run `select * from kv_entry`.

## Step 3 — All or nothing

The third entry has an invalid key:

```cmd
curl -i -X POST http://localhost:8080/kv/batch -H "Content-Type: application/json" -d "{\"entries\":[{\"key\":\"a1\",\"value\":\"1\"},{\"key\":\"a2\",\"value\":\"2\"},{\"key\":\"bad key\",\"value\":\"3\"}]}"
curl -i "http://localhost:8080/kv?prefix=a"
```

- The console shows `insert` for `a1` and `a2`. Are they in the table? Why not?
- Send the batch again without the bad entry. What do you get?

## Step 4 — Two servers, one database (stateless)

Keep node-A running. Run **`Lab 02 - 2 KvServer node-B`** (port 8081, same database file).

```cmd
curl -i -X PUT http://localhost:8080/kv/lang -H "Content-Type: application/json" -d "{\"value\":\"java\"}"
curl -i http://localhost:8081/kv/lang
curl http://localhost:8081/info
netstat -ano | findstr LISTENING | findstr java
```

- Look at the `X-Served-By` header of each answer.
- Find the process IDs of both servers in `netstat`. One of them listens on a third port: what is it? (`AUTO_SERVER=TRUE`)
- A load balancer sends request 1 to node-A and request 2 to node-B. Why does it work?

## Step 5 — No database, no rollback

Stop both servers. Run **`Lab 02 - 3 KvServer memory`** and send the batch of Step 3 again, then `curl "http://localhost:8080/kv?prefix=a"`.

- What is different? Which line in `KvService` did not help here, and why?

## Step 6 (optional, needs Docker) — PostgreSQL

```cmd
docker compose -f lab02-jpa\docker-compose.yml up -d
mvnw.cmd -pl lab02-jpa spring-boot:run -Dspring-boot.run.profiles=pg
```

Which Java file changed to go from H2 to PostgreSQL?

## Questions (for the instructor)

1. Why does the controller return `KvEntryResponse` and not the `KvEntry` entity?
2. `@Transactional` is on `KvService`, not on `KvController` or `JpaKvStore`. Why there?
3. `spring.jpa.open-in-view=false`: when is the database connection given back to the pool?
4. node-A and node-B: what would you have to change if a client's data were kept in a field of `KvService`?
