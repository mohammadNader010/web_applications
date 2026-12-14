# Lab Challenge — Unit of Work: money transfers

Java 21 · Spring Boot 3.5.15 · port 8080 · file-backed H2.

```bash
cd session06-spring-boot/lab-challenge
mvn spring-boot:run
# Or: ./mvnw spring-boot:run
```

Open this folder as a Maven project in IntelliJ; use `Lab - 1 BankServer`.

## Insert accounts before the first manual transfer

Hibernate creates an empty `bank_account` table. Open <http://localhost:8080/h2-console>, JDBC URL `jdbc:h2:file:./data/bank`, user `sa`, empty password. Run once:

```sql
INSERT INTO bank_account (id, owner, balance, version) VALUES
  ('ACC-01', 'ahmad', 1000, 0),
  ('ACC-02', 'sara', 1000, 0),
  ('ACC-03', 'ali', 1000, 0);
```

The ignored `data/bank.mv.db` survives restarts. Run from this directory each time to use the same database. Account creation remains an explicit SQL step; normal startup never resets balances.

```bash
curl http://localhost:8080/accounts
curl -i http://localhost:8080/transfers \
  -H 'Content-Type: application/json' \
  -d '{"from":"ACC-01","to":"ACC-02","amount":100}'
```

Expected first response: HTTP 201 with
`{"from":"ACC-01","fromBalance":900,"to":"ACC-02","toBalance":1100,"amount":100}`.

## Solution

`TransferRequest` validates nonblank account IDs and a positive amount. The controller returns 201. One service `@Transactional` boundary encloses both account updates, using Hibernate dirty checking. A missing destination after withdrawal, insufficient funds, or a version conflict rolls back the entire operation. `Account` and its supplied `@Version`, `withdraw` and `deposit` methods stay unchanged.

Concurrent stale updates return 409; clients may read current balances and retry. There is no automatic retry. Same-account transfers and destination balance overflow are rejected with 400. Amounts are integral units.

| Condition | HTTP |
| --- | --- |
| Successful transfer | 201 |
| Invalid/missing fields, malformed JSON, same account, overflow | 400 |
| Missing source/destination or GET account | 404 |
| Insufficient funds or concurrent modification | 409 |

Errors use `application/problem+json` with `ProblemDetail`.

## Verification

```bash
mvn test
# From repository root after building all Session 06 modules:
python3 scripts/verify_session06.py
```

The seven integration tests start a real HTTP server with an isolated in-memory H2 database and seed their own accounts. They verify successful transfers, invalid input, rollback, insufficient funds, overflow, 100 concurrent HTTP requests, and a deterministic optimistic-lock conflict. Concurrent results must match the number of successful responses exactly and preserve total funds. No manual server is required; in IntelliJ run `Lab - 2 Transfer Tests`.

The packaged-server smoke test uses temporary file databases and checks persistence across restarts, plus both lecture labs. It cleans up its own processes and data.

The supplied archive references `Lab - TransferCheck.pdf` and `edu.network.bank.client.TransferCheck`, but neither is included. These tests implement the available README/TODO contract; they are not the missing instructor grading tool and do not claim its 10-point score.
