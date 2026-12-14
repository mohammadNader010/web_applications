# Lab 01 — Beans, dependency injection, scanning, auto-configuration, profiles

**Time:** 14 min · **Ports:** 8080 (dev), 8081 (prod)

Session 05's `KvController` did everything: HTTP, rules and storage (a `ConcurrentHashMap` field). Now each job has its own bean:

```
KvController  ──►  KvService  ──►  KvStore (interface)
 (HTTP only)       (rules)          HashKvStore | SortedKvStore
```

Nobody calls `new`. Each class asks for what it needs in its **constructor**, and the Spring container passes the beans.

## Step 1 — What did the container build?

Run **`Lab 01 - 1 KvServer dev`** and read the `STARTUP REPORT` in the console.

```cmd
curl -i -X POST http://localhost:8080/kv -H "Content-Type: text/plain" -d "city=damascus"
curl -i http://localhost:8080/kv/city
curl -i "http://localhost:8080/kv?prefix=c"
curl -i -X PUT "http://localhost:8080/kv/bad%20key" -H "Content-Type: text/plain" -d "x"
```

- Which profile is active, and why, if you gave none?
- Which class is the `KvStore` bean? Where is it created? (Search for `HashKvStore`.)
- How many `KvService` objects exist? Which line of the report proves it?
- `bad key` gives 400. Which class decided that, and which class chose the status 400?

## Step 2 — Component scanning

```cmd
curl -i http://localhost:8080/stats
```

404, but `StatsController` exists and is correct. Compare its package with the package of `KvServerApplication`.
Move it into `edu.network.kv.web` (IntelliJ: select the class, **F6**), restart, try again.

## Step 3 — Profiles and properties

Stop the server. Run **`Lab 01 - 2 KvServer prod`**.

```cmd
curl -i http://localhost:8081/stats
```

- Port, node name and `kv.max-value-length` changed. Which files were read, in which order?
- Edit the run configuration: add `--kv.node-name=node-7` to *Program arguments*. Restart. Who wins: the command line or `application-prod.properties`?
- `kv.node-name=${KV_NODE_NAME:prod-node}`: what does the part after `:` do?

## Step 4 — Our own auto-configuration

Run **`Lab 01 - 3 KvServer debug report`** (`--debug`). In the console, find **CONDITIONS EVALUATION REPORT** and search for `KvStoreAutoConfiguration`.

Open `SortedKvStore` and remove the `//` in front of `@Component`. Run the debug configuration again.

- Where is `KvStoreAutoConfiguration` now in the report, and why?
- `KvStoreAutoConfiguration` is in package `edu.network.autoconfig`, outside the scan. How does Spring Boot find it? (`src/main/resources/META-INF/spring/…`)
- Name a bean Spring Boot creates for us in exactly the same way.

## Step 5 — Two candidates

Put `@Component` on `HashKvStore` too, and start the dev server. Read the error message.
Fix it with `@Primary` on `SortedKvStore`. Then remove `@Component` from `HashKvStore` again.

## Questions (for the instructor)

1. Why constructor injection with `final` fields, and not `@Autowired` on a field?
2. `KvService` is one object used by 100 Tomcat threads at the same time. What must be true of its fields?
3. What did we change in `KvController` and `KvService` in Step 4? What does that tell you about the interface?
4. `dev` and `prod` in one sentence each: what should be different between them, and what must stay the same?
