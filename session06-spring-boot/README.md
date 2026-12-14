# Session 06 — Spring Boot in depth

Java 21, Maven, Spring Boot 3.5.15. Each lab is a separate application; run one at a time because they default to port 8080.

```bash
cd session06-spring-boot
mvn clean package
cd lab01-layers  # or lab02-jpa / lab-challenge
mvn spring-boot:run
```

The lecture sources are imported from `Network_Applications`. The supplied Lab 01/02 POMs referenced a missing `lec-6` parent, restored here. The bank challenge remains independently buildable.

- [Lab 01](lab01-layers/README.md): dependency injection, profiles and auto-configuration. The unscanned `/stats` endpoint is an intentional exercise.
- [Lab 02](lab02-jpa/README.md): REST, JPA and transactions; optional PostgreSQL via Docker.
- [Challenge](lab-challenge/README.md): transactional money transfers.
- [Lecture](docs/Session06-Spring-Boot-in-Depth.pdf).

The task [TransferCheck PDF](docs/Lab%20-%20TransferCheck.pdf) was supplied separately and is now included. The instructor TransferCheck Java client remains absent from the archives. The solution covers the PDF requirements, its optional ordered-locking bonus, and a test-only rollback comparison.

## Verify the solution

```bash
mvn clean package
# From the repository root:
python3 scripts/verify_session06.py
```

[Recorded verification](RESULTS.md) includes the original challenge's seven integration tests, 100 concurrent requests, file persistence, and both lecture applications. Use Java 21 (set `JAVA_HOME` if another JDK is the system default).

[TransferCheck verification](TRANSFERCHECK_RESULTS.md) records the updated PDF checks and bonus profile.
