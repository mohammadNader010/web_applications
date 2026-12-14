# TransferCheck PDF verification — 2026-12-14

Requirements source: [Lab - TransferCheck.pdf](docs/Lab%20-%20TransferCheck.pdf), supplied separately after the original solution. Runtime: OpenJDK 21.0.13, Maven 3.10.0, Spring Boot 3.5.15.

## Requirements and implementation

| PDF requirement | Implementation / verification |
| --- | --- |
| At least three accounts, each initially ≥500 | README supplies three SQL INSERT rows at 1000, version 0; smoke test inserts three accounts before HTTP transfers |
| Nonblank IDs, positive amount, invalid input →400 | `TransferRequest` constraints, controller `@Valid`, base HTTP integration tests |
| Load both accounts before withdrawal | Service loads both before invoking the supplied account methods |
| One transaction for withdrawal and deposit | Service `@Transactional`, managed-entity dirty checking |
| Same account →400 | Service rejects equal account IDs before loading |
| Missing account →404 | `AccountNotFoundException` and ProblemDetail handler |
| Insufficient funds →409, neither balance changes | Unchanged `Account.withdraw`, handler and HTTP tests |
| Concurrency failure →409 | `ConcurrencyFailureException` ProblemDetail handler; 100-request base test |
| Successful POST →201 + balances | Controller and exact response/body checks |
| 100 concurrent transfers conserve funds, balances nonnegative, each 201 applied exactly once | Base HTTP test compares final balances to the successful-response count; no SQL balance updates during requests |
| Bonus: 30 concurrent requests, all 201 | `bonus` profile with `@Lock(PESSIMISTIC_WRITE)`; separate same-direction and opposite-direction HTTP tests |
| Compare with / without a transaction | Isolated test-only deposit-then-failed-withdrawal experiment using a real Spring transaction proxy |

## Build and test results

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH \
  mvn -B -f session06-spring-boot/pom.xml clean package
```

All three modules built successfully. **11 cases passed; 0 failures, 0 errors, 0 skipped.**

- Default optimistic mode, 100 concurrent transfers: **15 HTTP 201, 85 HTTP 409**, total funds **3000**. Final balances matched exactly 15 successful transfers. Counts depend on scheduling.
- Bonus mode, same direction: **30 HTTP 201, 0 conflicts**, balances **970 / 1030 / 1000**.
- Bonus mode, opposite directions: **30 HTTP 201, 0 conflicts**, balances **1000 / 1000 / 1000**. Both directions obtain locks in the same ID order, avoiding circular waits.
- Without an outer transaction: deposit commits, then insufficient-funds exception leaves source **1000**, destination **2001**. This deliberately unsafe demonstration exists only in test sources.
- With `@Transactional`: the same exception rolls back even the flushed deposit; source **1000**, destination **1000**.

## Constraints and limits

`Account.java` (including `withdraw`, `deposit`, and `@Version`) and `AccountController.java` are unchanged from the original imported starter. Only the allowed repository extension adds the locking query. The application does not catch a failed transfer and continue. Test fixtures insert accounts before experiments; tests never issue SQL UPDATE statements to change balances during requests.

The bonus uses database row locks held until transaction completion, not Java `synchronized`, so coordination happens at the database. It serializes competing account changes; lock timeouts, insufficient funds, or external writers may still cause failures outside the verified workload. Default mode retains the PDF's optimistic-locking exercise and 409 responses.

The instructor's `edu.network.bank.client.TransferCheck` implementation is absent from both supplied RAR files. The original checker was neither modified nor executed, and no original 10-point score is claimed. The local integration tests are independent evidence for the documented requirements.

## Packaged-server checks

```bash
JAVA_HOME=/usr/lib/jvm/java-21-openjdk PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH \
  python3 scripts/verify_session06.py
```

All checks passed: Lab 01 dev/prod, Lab 02 batch rollback and shared/persistent H2, bank SQL setup and successful transfer, restart preserving 900/1100 balances, then a reverse transfer under the packaged `bonus` profile returning both balances to 1000. The script stopped its servers and deleted temporary data.
