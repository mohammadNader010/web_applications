# Session 06 verification — 2026-12-14

Environment: OpenJDK 21.0.13, Maven 3.10.0, Spring Boot 3.5.15. These are local functional checks, not benchmark guarantees.

## Build and challenge integration tests

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH \
  mvn -B -f session06-spring-boot/pom.xml clean package
```

All three modules: **BUILD SUCCESS**. Seven challenge integration tests passed; zero failures, errors or skipped tests.

- HTTP 201 returns correct new balances, persisted in the database.
- Missing/invalid fields, malformed JSON and same-account transfers return 400 without changing balances.
- Missing source/destination and missing account GET return 404. A missing destination rolls back the withdrawal already made in the service.
- Insufficient funds return 409; transferring the full balance leaves zero in the source.
- Destination overflow returns 400 and rolls back withdrawal.
- 100 simultaneous HTTP requests transferring one unit: **15 created, 85 conflicts**, total balance **3000**. Final source/target balances exactly matched successful responses. Counts vary with scheduling.
- Two transactions deliberately read the same versions: one commits, one fails with an optimistic-lock conflict. Only one transfer changes the two balances.

## Packaged applications

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH \
  python3 scripts/verify_session06.py
```

All smoke checks passed:

- Lab 01: dev and prod profiles start; HTTP write/read succeeds. `/stats` remains 404 as the supplied component-scanning exercise requires.
- Lab 02: create returns 201, replace returns 200, invalid batch returns 400 with no partial rows. A second application reads the first application's writes through shared file-backed H2. Data survives a restart.
- Challenge: packaged server creates the empty schema; explicit SQL inserts three accounts; POST transfers 100 units with HTTP 201. After restarting the process, balances remain 900 and 1100.

The smoke script used temporary ports and database files, then stopped every process it started. PostgreSQL/Docker was not exercised (optional lecture step). The original instructor TransferCheck/PDF are absent from the supplied archive; no claim is made about its unavailable 10-point grader.
