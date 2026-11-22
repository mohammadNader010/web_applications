# Session 3: actual integration results

UTC: 2026-11-16T06:46:55.081991+00:00

Run: `PATH=/usr/lib/jvm/java-21-openjdk/bin:$PATH python3 scripts/verify_session3.py`

All network scenarios use localhost:6000. Timings are measurements, not guarantees.

```text
openjdk version "21.0.12.1" 2026-08-18
OpenJDK Runtime Environment (build 21.0.12.1+1)
OpenJDK 64-Bit Server VM (build 21.0.12.1+1, mixed mode, sharing)

ConcurrentKvServer baseline:
--> Testing Server with 50 concurrent connections...

===== BENCHMARK RESULTS =====
Total Time Taken : 89 ms
Successful Reqs : 50 / 50
Failed / Timeout : 0 / 50
Avg Latency      : 65.0 ms
Throughput       : 561 req/sec

ConcurrentKvServer, 200 persistent clients:
[METRICS] connected=200 active=8 queued=192 platform=15 success=58 failed=0 timeouts=0 accepted=250 rejected=0

--> Testing Server with 50 concurrent connections...

===== BENCHMARK RESULTS =====
Total Time Taken : 3077 ms
Successful Reqs : 0 / 50
Failed / Timeout : 50 / 50
Throughput       : 0 req/sec

PASS: fixed-pool saturation persists beyond the 15s idle timeout

PASS: ConcurrentKvServer and IdleClients terminated without a forced kill

VirtualKvServer baseline:
--> Testing Server with 50 concurrent connections...

===== BENCHMARK RESULTS =====
Total Time Taken : 108 ms
Successful Reqs : 50 / 50
Failed / Timeout : 0 / 50
Avg Latency      : 80.6 ms
Throughput       : 462 req/sec

VirtualKvServer, 200 persistent clients:
[METRICS] connected=200 active=200 queued=0 platform=28 success=250 failed=0 timeouts=0 accepted=250 rejected=0

--> Testing Server with 50 concurrent connections...

===== BENCHMARK RESULTS =====
Total Time Taken : 81 ms
Successful Reqs : 50 / 50
Failed / Timeout : 0 / 50
Avg Latency      : 54.6 ms
Throughput       : 617 req/sec

PASS: VirtualKvServer and IdleClients terminated without a forced kill

VirtualKvServer, 2000 persistent clients:
[METRICS] connected=2000 active=2000 queued=0 platform=28 success=2000 failed=0 timeouts=0 accepted=2000 rejected=0

--> Testing Server with 50 concurrent connections...

===== BENCHMARK RESULTS =====
Total Time Taken : 77 ms
Successful Reqs : 50 / 50
Failed / Timeout : 0 / 50
Avg Latency      : 52.2 ms
Throughput       : 649 req/sec

PASS: VirtualKvServer and IdleClients terminated without a forced kill

CarrierHop: 8 virtual threads; 8 changed carriers (scheduling-dependent)
VirtualThread[#30]/runnable@ForkJoinPool-1-worker-2
VirtualThread[#35]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#31]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#28]/runnable@ForkJoinPool-1-worker-1
VirtualThread[#32]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#34]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#36]/runnable@ForkJoinPool-1-worker-1
VirtualThread[#33]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#32]/runnable@ForkJoinPool-1-worker-7
VirtualThread[#30]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#31]/runnable@ForkJoinPool-1-worker-7
VirtualThread[#35]/runnable@ForkJoinPool-1-worker-7
VirtualThread[#33]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#28]/runnable@ForkJoinPool-1-worker-7
VirtualThread[#34]/runnable@ForkJoinPool-1-worker-1
VirtualThread[#36]/runnable@ForkJoinPool-1-worker-6
VirtualThread[#32]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#31]/runnable@ForkJoinPool-1-worker-8
VirtualThread[#35]/runnable@ForkJoinPool-1-worker-2
VirtualThread[#30]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#33]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#28]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#34]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#36]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#32]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#33]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#28]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#34]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#35]/runnable@ForkJoinPool-1-worker-8
VirtualThread[#31]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#36]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#30]/runnable@ForkJoinPool-1-worker-3
VirtualThread[#32]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#33]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#30]/runnable@ForkJoinPool-1-worker-4
VirtualThread[#28]/runnable@ForkJoinPool-1-worker-2
VirtualThread[#34]/runnable@ForkJoinPool-1-worker-8
VirtualThread[#31]/runnable@ForkJoinPool-1-worker-5
VirtualThread[#36]/runnable@ForkJoinPool-1-worker-2
VirtualThread[#35]/runnable@ForkJoinPool-1-worker-3

Pinning mode=sync:
GET latency while SLOW calls run : 3769.8 ms
All 4 SLOW calls finished in : 4120.4 ms

PASS: JDK pinning trace includes ConcurrentKvServer.slowRequest

Pinning mode=lock:
GET latency while SLOW calls run : 2.9 ms
All 4 SLOW calls finished in : 2093.5 ms

[ADMISSION] attempts=300 accepted=100 rejected(BUSY)= 200 failed=0

[ADMISSION] attempts=300 accepted=100 rejected(BUSY)= 200 failed=0

KvClient at capacity: BUSY Server Overloaded - Please Retry

[ADMISSION] attempts=300 accepted=100 rejected(BUSY)= 200 failed=0

PASS: permits reused after disconnect/invalid frames; shutdown closes idle sockets

All Session 3 integration checks passed.
```
