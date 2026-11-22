import java.io.*;
import java.net.*;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;

/** STATS challenge with optional periodic diagnostics and graceful shutdown. */
public class LiveMetricsKvServer implements AutoCloseable {
    private static final byte SET = 0x01, GET = 0x02, DEL = 0x03, STATS = 0x04;
    private static final byte OK = 0x10, NOT_FOUND = 0x11, ERROR = 0x12;
    private final ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();
    private final ThreadPoolExecutor workers = (ThreadPoolExecutor) Executors.newFixedThreadPool(8);
    private final ScheduledExecutorService reporter = Executors.newSingleThreadScheduledExecutor();
    private final Set<Socket> connections = ConcurrentHashMap.newKeySet();
    private final AtomicLong accepted = new AtomicLong(), totalRequests = new AtomicLong();
    private final AtomicLong errors = new AtomicLong(), timeouts = new AtomicLong();
    private final AtomicInteger activeConnections = new AtomicInteger();
    private final ServerSocket server = new ServerSocket();
    private volatile boolean running = true;

    public LiveMetricsKvServer() throws IOException { }

    public static void main(String[] args) throws IOException {
        try (LiveMetricsKvServer app = new LiveMetricsKvServer()) {
            Runtime.getRuntime().addShutdownHook(new Thread(app::close));
            app.start(args.length > 0 ? Integer.parseInt(args[0]) : 6000);
        }
    }

    public void start(int port) throws IOException {
        server.setReuseAddress(true);
        server.bind(new InetSocketAddress("0.0.0.0", port), 50);
        System.out.println("[SERVER] Listening on port " + server.getLocalPort() + " with 8 worker threads.");
        reporter.scheduleAtFixedRate(this::printMetrics, 1, 1, TimeUnit.SECONDS);
        while (running) {
            try {
                Socket socket = server.accept();
                connections.add(socket);
                accepted.incrementAndGet();
                if (!running) {
                    connections.remove(socket);
                    socket.close();
                    break;
                }
                try {
                    socket.setTcpNoDelay(true);
                    socket.setSoTimeout(15_000);
                    workers.execute(() -> serve(socket));
                } catch (IOException | RejectedExecutionException e) {
                    connections.remove(socket);
                    socket.close();
                    if (running) throw e;
                }
            } catch (SocketException e) {
                if (running) throw e;
            }
        }
    }

    private void serve(Socket socket) {
        activeConnections.incrementAndGet();
        try (socket;
             var in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             var out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            while (running) {
                Frame request = Frame.readFrom(in);
                Frame response = process(request);
                if (response.type() == ERROR) errors.incrementAndGet();
                response.writeTo(out);
            }
        } catch (SocketTimeoutException e) {
            timeouts.incrementAndGet();
        } catch (EOFException e) {
            // Normal client disconnect.
        } catch (IOException e) {
            if (running) errors.incrementAndGet();
        } finally {
            activeConnections.decrementAndGet();
            connections.remove(socket);
        }
    }

    private Frame process(Frame req) {
        String body = req.text();
        if (req.type() == SET && body.indexOf('=') <= 0) {
            return Frame.of(ERROR, req.requestId(), "Format: key=value");
        }
        if (req.type() == STATS && req.payload().length != 0) {
            return Frame.of(ERROR, req.requestId(), "STATS requires an empty payload");
        }
        if (req.type() >= SET && req.type() <= STATS) totalRequests.incrementAndGet();
        return switch (req.type()) {
            case SET -> {
                int split = body.indexOf('=');
                store.put(body.substring(0, split), body.substring(split + 1));
                yield Frame.of(OK, req.requestId(), "");
            }
            case GET -> {
                String value = store.get(body);
                yield Frame.of(value == null ? NOT_FOUND : OK, req.requestId(), value == null ? "" : value);
            }
            case DEL -> Frame.of(store.remove(body) == null ? NOT_FOUND : OK, req.requestId(), "");
            case STATS -> Frame.of(OK, req.requestId(),
                    "active:" + activeConnections.get() + ",total:" + totalRequests.get());
            default -> Frame.of(ERROR, req.requestId(), "Unknown command type: " + req.type());
        };
    }

    private void printMetrics() {
        // Individual atomic counters are safe; the combined snapshot is approximate during traffic.
        System.out.printf("[METRICS] accepted=%d active=%d queued=%d requests=%d errors=%d timeouts=%d keys=%d%n",
                accepted.get(), activeConnections.get(), workers.getQueue().size(), totalRequests.get(),
                errors.get(), timeouts.get(), store.size());
    }

    @Override
    public synchronized void close() {
        if (!running) return;
        running = false;
        try { server.close(); } catch (IOException ignored) { }
        reporter.shutdownNow();
        connections.forEach(socket -> { try { socket.close(); } catch (IOException ignored) { } });
        workers.shutdown();
        try {
            if (!workers.awaitTermination(3, TimeUnit.SECONDS)) workers.shutdownNow();
        } catch (InterruptedException e) {
            workers.shutdownNow();
            Thread.currentThread().interrupt();
        }
    }
}
