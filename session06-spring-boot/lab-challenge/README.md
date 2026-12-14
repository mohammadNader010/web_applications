# Lab Challenge — Unit of Work: money transfers

**Time:** 30 min · **Port:** 8080 · Java 21 · Spring Boot 3.5.15

A project of its own: open **this folder** (`lab-challenge`) in IntelliJ. The run configurations appear at the top right: `Lab - 1 BankServer` and `Lab - 2 TransferCheck`.

The task is in **`Lab - TransferCheck.pdf`**. Short version: `POST /transfers` moves money from one account to another. A transfer changes **two rows**: both change, or neither does, even when 100 clients transfer at the same moment.

```
POST /transfers   {"from":"ACC-01","to":"ACC-02","amount":100}
  201  {"from":"ACC-01","fromBalance":900,"to":"ACC-02","toBalance":1100,"amount":100}
```

Files with `TODO`: `transfer/TransferRequest.java`, `transfer/TransferService.java`, `transfer/TransferController.java`, `web/ApiErrorHandler.java` (package `edu.network.bank`).

## Step 0 — Define the accounts in the database first

1. Run **`Lab - 1 BankServer`**. Hibernate creates the table `BANK_ACCOUNT`, empty.
2. Open http://localhost:8080/h2-console. JDBC URL `jdbc:h2:file:./data/bank`, user `sa`, empty password.
3. Insert **at least 3 accounts with a balance of at least 500**. Write the `INSERT` statements yourself: columns `id`, `owner`, `balance`, `version` (start the version at 0).
4. Check: `curl http://localhost:8080/accounts`

The database is the file `data\bank.mv.db`: the accounts stay after a restart.

## Test

Run **`Lab - 2 TransferCheck`** while the server runs. It reads the balances first, so you can run it again and again. Without accounts it stops and tells you what to insert. The unchanged project scores 0 / 10.

Without IntelliJ, the server: `mvnw.cmd spring-boot:run`
