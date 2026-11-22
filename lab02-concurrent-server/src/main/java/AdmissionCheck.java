import java.io.*;
import java.net.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;

/** AdmissionCheck [attempts=300] [port=6000] [capacity=100]. One burst; admitted connections stay open until every attempt has a response. */
public class AdmissionCheck {
    public static void main(String[] args) throws Exception {
        int count = args.length > 0 ? Integer.parseInt(args[0]) : 300;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 6000;
        int capacity = args.length > 2 ? Integer.parseInt(args[2]) : 100;
        if (count <= 0 || capacity <= 0) throw new IllegalArgumentException("Attempts and capacity must be positive");
        var start = new CountDownLatch(1);
        var responded = new CountDownLatch(count);
        var accepted = new AtomicInteger();
        var rejected = new AtomicInteger();
        var failed = new AtomicInteger();
        try (var clients = Executors.newVirtualThreadPerTaskExecutor()) {
            for (int i = 0; i < count; i++) {
                int id = i;
                clients.submit(() -> {
                    try (Socket socket = new Socket()) {
                        try {
                            start.await();
                            socket.connect(new InetSocketAddress("localhost", port), 3000);
                            socket.setSoTimeout(5000);
                            Frame.of(ConcurrentKvServer.GET, id, "admission-probe").writeTo(new DataOutputStream(socket.getOutputStream()));
                            Frame response = Frame.readFrom(new DataInputStream(socket.getInputStream()));
                            if (response.requestId() != id) throw new IOException("requestId mismatch");
                            if (response.type() == ConcurrentKvServer.BUSY) {
                                if (!response.text().equals("Server Overloaded - Please Retry"))
                                    throw new IOException("Unexpected BUSY payload");
                                rejected.incrementAndGet();
                            }
                            else if (response.type() == ConcurrentKvServer.NOT_FOUND || response.type() == ConcurrentKvServer.OK)
                                accepted.incrementAndGet();
                            else throw new IOException("Unexpected status");
                        } catch (Exception e) { failed.incrementAndGet(); }
                        finally { responded.countDown(); }
                        // Prevent quick disconnects from recycling permits during the same burst.
                        if (!responded.await(10, TimeUnit.SECONDS)) System.err.println("Burst did not finish within 10s");
                    } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
                    catch (IOException e) { System.err.println(e.getMessage()); }
                });
            }
            start.countDown();
        }
        System.out.printf("[ADMISSION] attempts=%d accepted=%d rejected(BUSY)= %d failed=%d%n",
                count, accepted.get(), rejected.get(), failed.get());
        if (failed.get() != 0 || accepted.get() != Math.min(count, capacity) || rejected.get() != Math.max(0, count - capacity))
            throw new AssertionError("Run against a fresh VirtualKvServer admission; check the configured capacity and ensure no other clients are connected");
    }
}
