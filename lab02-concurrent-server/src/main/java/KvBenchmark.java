import java.io.*;
import java.net.Socket;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
public class KvBenchmark {
    public static void main(String[] args) throws InterruptedException {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 6000;
        int totalClients = 50;
        ExecutorService clientPool = Executors.newFixedThreadPool(totalClients);
        CountDownLatch startSignal = new CountDownLatch(1); // Synchronized release latch for all threads
        CountDownLatch doneSignal = new CountDownLatch(totalClients);
        AtomicInteger successful = new AtomicInteger(0);
        AtomicInteger failed = new AtomicInteger(0);
        AtomicLong latencySumNanos = new AtomicLong(0);    // added: average latency for the comparison table
        System.out.println("--> Testing Server with " + totalClients + " concurrent connections...");
        long start = System.currentTimeMillis();
        for (int i = 0; i < totalClients; i++) {
            final int id = i + 1;
            clientPool.execute(() -> {
                try {
                    startSignal.await(); // Wait for release signal to ensure true concurrency
                    long t0 = System.nanoTime();
                    try (Socket s = new Socket()) {
                        s.connect(new java.net.InetSocketAddress(host, port), 3000);
                        s.setSoTimeout(3000); // 3-second read timeout
                        var in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
                        var out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
                        // Send test SET request frame
                        Frame.of((byte) 0x01, id, "user_" + id + "=active").writeTo(out);
                        Frame resp = Frame.readFrom(in);
                        if (resp.type() == 0x10 && resp.requestId() == id) { // 0x10 = OK
                            successful.incrementAndGet();
                            latencySumNanos.addAndGet(System.nanoTime() - t0);
                        } else {
                            failed.incrementAndGet();
                        }
                    }
                } catch (Exception e) {
                    failed.incrementAndGet();
                } finally {
                    doneSignal.countDown();
                }
            });
        }
        startSignal.countDown(); // Release all client threads simultaneously
        doneSignal.await();      // Wait for all threads to complete
        clientPool.shutdown();
        long duration = System.currentTimeMillis() - start;
        System.out.println("\n===== BENCHMARK RESULTS =====");
        System.out.println("Total Time Taken : " + duration + " ms");
        System.out.println("Successful Reqs : " + successful.get() + " / " + totalClients);
        System.out.println("Failed / Timeout : " + failed.get() + " / " + totalClients);
        if (successful.get() > 0) {
            System.out.printf("Avg Latency      : %.1f ms%n", latencySumNanos.get() / 1e6 / successful.get());
        }
        if (duration > 0) {
            System.out.println("Throughput       : " + (successful.get() * 1000L / duration) + " req/sec");
        }
    }
}
