import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** java NioLoadTest [clients=50] [holdSeconds=60] [host=localhost] [port=6000] */
public class NioLoadTest {
    public static void main(String[] args) throws Exception {
        int clients = args.length > 0 ? Integer.parseInt(args[0]) : 50;
        int holdSeconds = args.length > 1 ? Integer.parseInt(args[1]) : 60;
        String host = args.length > 2 ? args[2] : "localhost";
        int port = args.length > 3 ? Integer.parseInt(args[3]) : 6000;
        if (clients <= 0 || holdSeconds < 0) throw new IllegalArgumentException("clients > 0, holdSeconds >= 0 required");
        AtomicInteger ok = new AtomicInteger(), failed = new AtomicInteger();
        AtomicLong elapsedSum = new AtomicLong();
        CountDownLatch start = new CountDownLatch(1), allAnswered = new CountDownLatch(clients);
        CountDownLatch release = new CountDownLatch(1);
        long began = System.nanoTime();
        try (var executor = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < clients; i++) {
                final int id = i;
                executor.submit(() -> {
                    boolean answered = false;
                    try (Socket socket = new Socket()) {
                        start.await();
                        long t0 = System.nanoTime();
                        socket.connect(new InetSocketAddress(host, port), 5000);
                        socket.setSoTimeout(30_000);
                        socket.setTcpNoDelay(true);
                        var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
                        var out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
                        out.println("SET user" + id + "=v" + id);
                        String r1 = in.readLine();
                        out.println("GET user" + id);
                        String r2 = in.readLine();
                        if (!"OK Stored".equals(r1) || !("OK v" + id).equals(r2))
                            throw new IllegalStateException("Unexpected SET/GET reply");
                        elapsedSum.addAndGet(System.nanoTime() - t0);
                        ok.incrementAndGet();
                        answered = true;
                        allAnswered.countDown();
                        release.await(); // Keep every successful connection until the shared hold ends.
                    } catch (Exception e) {
                        if (!answered) failed.incrementAndGet();
                        System.err.println("Client " + id + ": " + e);
                        if (e instanceof InterruptedException) Thread.currentThread().interrupt();
                    } finally {
                        if (!answered) allAnswered.countDown();
                    }
                });
            }
            start.countDown();
            try {
                allAnswered.await();
                System.out.printf("--> %d clients answered in %.3f ms%n", clients, (System.nanoTime() - began) / 1e6);
                System.out.println("--> OK: " + ok.get() + " | FAILED: " + failed.get());
                if (ok.get() > 0) System.out.printf("--> Mean connect+SET+GET: %.3f ms%n", elapsedSum.get() / 1e6 / ok.get());
                System.out.println("--> Holding connections for " + holdSeconds + "s ... count the server threads now!");
                Thread.sleep(holdSeconds * 1000L);
            } finally {
                release.countDown();
            }
        }
        System.out.println("--> Done, all connections closed.");
        if (failed.get() > 0) throw new AssertionError("Load test had failed clients");
    }
}
