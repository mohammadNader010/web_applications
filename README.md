# Java Network Applications

A university coursework repository exploring how Java TCP servers handle multiple clients. The project builds an in-memory key-value service using four execution models: sequential blocking I/O, a fixed thread pool, virtual threads, and a single-threaded NIO event loop.

Each lab includes runnable Java programs, client tools, and real TCP integration tests. The experiments make blocking, concurrency, overload, and latency observable rather than relying only on theoretical comparisons.

## What is implemented

| Coursework | Implementation | Main experiments |
| --- | --- | --- |
| TCP foundations and Session 02 — Multithreading | Sequential server, eight-worker concurrent server, live metrics | Binary framing, silent clients, worker saturation, thread-safe storage, STATS |
| Session 03 — Virtual Threads | Virtual-thread server sharing the concurrent server's protocol handler | Persistent connections, carrier changes, JDK 21 pinning, admission control, BUSY responses |
| Session 04 — Java NIO & Event Loop | Non-blocking channels and one Selector on `main` | 50 connected clients, partial reads/writes, UTF-8 lines, event-loop freezing and recovery |

The Session 02 STATS challenge and Session 03 capacity-50 challenge are implemented. Session 04 currently contains the two baseline labs; its lecture challenge is pending.

Spring Boot coursework is in [Session 06](session06-spring-boot/README.md) (Java 21 + Maven), including layers, JPA, and a bank transfer challenge.

## Project structure

```text
web_programming_java/
├── lab01-sequential-server/         # Blocking server: one connection at a time
├── lab02-concurrent-server/         # Fixed pool + Session 03 virtual-thread modes
├── lab03-live-metrics-challenge/    # Fixed-pool server with live statistics
├── session04-java-nio/
│   ├── lab01-nio-server/            # NioKvServer, NioClient, NioLoadTest
│   ├── lab02-freeze-the-loop/       # LatencyProbe; reuses the Lab 01 server
│   ├── README.md
│   └── RESULTS.md
├── scripts/                        # Build scripts and TCP verification suites
├── docs/                           # Supporting coursework material
├── SESSION2_README.md              # Detailed Session 02 walkthrough
├── SESSION3_README.md              # Detailed Session 03 walkthrough
└── README.md
```

Each lab keeps Java sources in `src/main/java/` and compiled classes in its own ignored `build/` directory. Repeated class names in the older labs are intentional: compile and run each lab with its own classpath.

## Requirements

- **JDK 21**, including `java`, `javac`, and `jcmd`.
- **Python 3** for integration tests.
- **Bash** for the build scripts.

The TCP labs require no third-party Java dependencies, Maven, or Gradle. Session 06 requires Maven and downloads Spring Boot dependencies. Use JDK 21 to reproduce the recorded virtual-thread pinning experiment; behavior differs across JVM releases.

Run the following commands from the repository root. Servers default to TCP port **6000**, so run one server at a time or choose a different port.

## Quick start: NIO server

Build Session 04 and start the server:

```bash
./scripts/build_session04.sh
java -cp session04-java-nio/lab01-nio-server/build NioKvServer
```

Open another terminal in the repository root:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioClient
```

Try these interactive commands:

```text
SET name=Ali
GET name
GET missing
SLOW 3000
QUIT
```

The server replies with `OK Stored`, `OK Ali`, `NOT_FOUND`, or `OK Slept 3000 ms`. The client also prints elapsed time. `QUIT` closes the interactive client.

Test 50 clients and keep their connections open for 60 seconds:

```bash
java -cp session04-java-nio/lab01-nio-server/build NioLoadTest 50 60
```

The expected functional result is `OK: 50 | FAILED: 0`; timings depend on the machine and workload.

To observe event-loop blocking, run the probe in another terminal, then send `SLOW 3000` from the interactive client:

```bash
java -cp session04-java-nio/lab02-freeze-the-loop/build:session04-java-nio/lab01-nio-server/build LatencyProbe 200
```

`200` is the number of GET requests, with a 200ms pause between responses and subsequent requests. On Windows, use `;` instead of `:` in the classpath. The probe's unrelated GET requests wait while `SLOW` blocks the server's only application thread.

## Run the blocking and virtual-thread labs

Build the earlier labs:

```bash
./scripts/build.sh
```

Start one of these servers:

| Server | Command |
| --- | --- |
| Sequential | `java -cp lab01-sequential-server/build KvServer` |
| Fixed pool, eight workers | `java -cp lab02-concurrent-server/build ConcurrentKvServer` |
| Live metrics | `java -cp lab03-live-metrics-challenge/build LiveMetricsKvServer` |
| Virtual threads | `java -cp lab02-concurrent-server/build VirtualKvServer plain` |
| Virtual threads, capacity 100 | `java -cp lab02-concurrent-server/build VirtualKvServer admission` |
| Virtual threads, capacity 50 | `java -cp lab02-concurrent-server/build VirtualKvServer challenge` |

For example, with `ConcurrentKvServer` running, use another terminal:

```bash
java -cp lab02-concurrent-server/build KvClient SET 'name=Ali'
java -cp lab02-concurrent-server/build KvClient GET name
java -cp lab02-concurrent-server/build KvClient STATS
java -cp lab02-concurrent-server/build KvClient DEL name
java -cp lab02-concurrent-server/build KvBenchmark
```

See the session guides for silent-client tests, persistent-client loads, pinning experiments, and overload demonstrations.

## Two independent protocols

| | Earlier labs: Sessions 02–03 | Session 04 |
| --- | --- | --- |
| Transport | TCP | TCP |
| Framing | Binary: type (1 byte), request ID (4 bytes), payload length (4 bytes), payload | Newline-terminated UTF-8 text |
| Commands | SET, GET, DEL; STATS in Labs 02/03; SLOW in the Lab 02 implementation | SET, GET, SLOW |
| Client | The corresponding lab's `KvClient` | `NioClient` |
| Size limit | 1 MiB payload | 1024-byte command line, including LF |

The binary protocol uses big-endian integers and echoes the request ID. The NIO labs do not use `Frame.java`. Clients from one protocol cannot communicate with servers from the other.

All implementations store data in memory. Each running server has its own key-value map, which is lost when the process stops.

## Verification

Build both sets of labs, stop manually started servers, and run the suites sequentially:

```bash
./scripts/build.sh
./scripts/build_session04.sh

python3 scripts/verify.py
python3 scripts/verify_session3.py
python3 scripts/verify_session3_challenge.py
python3 scripts/verify_session04.py
```

For a shorter Session 04 check:

```bash
python3 scripts/verify_session04.py --quick
```

The tests launch and clean up their own processes. They cover protocol validation, TCP streaming, concurrency, connection cleanup, overload, and blocking behavior. Session 04 also tests real partial writes and inspects the server thread dump with `jcmd`.

The full Session 04 suite includes a 60-second connection hold and a 200-request latency probe. The quick mode uses shorter experiments. Older verification scripts regenerate their tracked results documents, so review those changes after running them.

## Documentation and recorded results

Detailed walkthroughs are primarily in Arabic, with English technical terminology.

| Topic | Guide | Recorded results |
| --- | --- | --- |
| Session 02: blocking I/O and multithreading | [Session 02 guide](SESSION2_README.md) | [Baseline and saturation](RESULTS.md) |
| Session 02: STATS challenge | [STATS guide](STATS_CHALLENGE.md) | [Challenge checks](CHALLENGE_RESULTS.md) |
| Session 03: virtual threads | [Session 03 guide](SESSION3_README.md) | [Integration results](SESSION3_RESULTS.md) |
| Session 03: capacity-50 challenge | [Challenge guide](SESSION3_CHALLENGE.md) | [Challenge results](SESSION3_CHALLENGE_RESULTS.md) |
| Session 04: NIO and Event Loop | [Session 04 guide](session04-java-nio/README.md) | [Load and latency results](session04-java-nio/RESULTS.md) |

Lab-specific guides: [Sequential server](lab01-sequential-server/README.md), [Concurrent server](lab02-concurrent-server/README.md), [Live metrics](lab03-live-metrics-challenge/README.md), [NIO server](session04-java-nio/lab01-nio-server/README.md), and [Freeze the loop](session04-java-nio/lab02-freeze-the-loop/README.md).

Recorded measurements come from actual local executions and are not performance guarantees.

## Scope and learning takeaways

This repository is an educational comparison of server execution models. It demonstrates why accepting a TCP connection is different from serving it, why idle clients can saturate a fixed pool, and why non-blocking sockets do not prevent application code from blocking an event loop.

The fixed-pool examples have unbounded task queues, read timeouts do not enforce a total request deadline, and virtual-thread admission limits do not cap every temporary rejection task. The NIO `SLOW` operation deliberately freezes the loop for the experiment. Persistence, authentication, TLS, and production deployment are outside the implemented coursework scope.
