import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.lang.management.ManagementFactory;
import java.util.Set;
import java.util.concurrent.*;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.concurrent.atomic.AtomicLong;
import java.util.concurrent.locks.ReentrantLock;

public class ConcurrentKvServer {
    public static final byte SET = 0x01, GET = 0x02, DEL = 0x03, STATS = 0x04, SLOW = 0x05;
    public static final byte OK = 0x10, NOT_FOUND = 0x11, ERROR = 0x12, BUSY = 0x13;
    private final AtomicInteger activeConnections = new AtomicInteger();
    private final AtomicLong totalRequests = new AtomicLong();
    private final AtomicLong successful = new AtomicLong(), failed = new AtomicLong(), timeouts = new AtomicLong();
    private final AtomicLong accepted = new AtomicLong(), rejected = new AtomicLong();
    private final ConcurrentHashMap<String, String> store = new ConcurrentHashMap<>();
    private final Set<Socket> connections = ConcurrentHashMap.newKeySet();
    private final ExecutorService workerPool;
    private final ScheduledExecutorService metrics = Executors.newSingleThreadScheduledExecutor();
    private final Semaphore admission;
    private final String slowMode;
    private volatile boolean stopping;
    private ServerSocket listener;

    public ConcurrentKvServer() { this(false, 0, "lock"); }

    // Session 3 reuses the same connection loop, store and protocol handler.
    ConcurrentKvServer(boolean virtual, int capacity, String slowMode) {
        workerPool = virtual ? Executors.newVirtualThreadPerTaskExecutor() : Executors.newFixedThreadPool(8);
        admission = capacity > 0 ? new Semaphore(capacity) : null;
        this.slowMode = slowMode;
    }

    public static void main(String[] args) throws IOException {
        new ConcurrentKvServer().start(args.length > 0 ? Integer.parseInt(args[0]) : 6000);
    }

    public void start(int port) throws IOException {
        Thread hook = new Thread(this::shutdown, "server-shutdown");
        Runtime.getRuntime().addShutdownHook(hook);
        try (ServerSocket serverSocket = new ServerSocket()) {
            listener = serverSocket;
            serverSocket.setReuseAddress(true);
            serverSocket.bind(new InetSocketAddress("127.0.0.1", port), 512);
            System.out.println("[SERVER] Listening on localhost:" + port + " mode="
                    + (workerPool instanceof ThreadPoolExecutor ? "fixed-8" : "virtual")
                    + " admission=" + (admission == null ? "unlimited" : admission.availablePermits()) + " slow=" + slowMode);
            metrics.scheduleAtFixedRate(this::printMetrics, 1, 1, TimeUnit.SECONDS);
            while (!stopping) {
                Socket socket = serverSocket.accept();
                try {
                    socket.setTcpNoDelay(true);
                    socket.setSoTimeout(15_000);
                    connections.add(socket);
                    boolean admitted = admission == null || admission.tryAcquire();
                    if (admitted) accepted.incrementAndGet(); else rejected.incrementAndGet();
                    try {
                        workerPool.execute(() -> {
                            try {
                                if (admitted) handleClient(socket); else rejectClient(socket);
                            } finally {
                                connections.remove(socket);
                                if (admitted && admission != null) admission.release();
                            }
                        });
                    } catch (RejectedExecutionException e) {
                        connections.remove(socket);
                        if (admitted && admission != null) admission.release();
                        throw e;
                    }
                } catch (IOException | RuntimeException e) {
                    connections.remove(socket);
                    socket.close();
                    throw e;
                }
            }
        } catch (SocketException e) {
            if (!stopping) throw e;
        } finally {
            shutdown();
            try { Runtime.getRuntime().removeShutdownHook(hook); }
            catch (IllegalStateException ignored) { /* JVM shutdown is already in progress. */ }
        }
    }

    private void handleClient(Socket socket) {
        activeConnections.incrementAndGet();
        System.out.println("[CONNECT] " + socket.getRemoteSocketAddress() + " handled by " + Thread.currentThread().getName());
        try (socket;
             var in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
             var out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()))) {
            while (true) {
                Frame req = Frame.readFrom(in);
                Frame resp = processRequest(req);
                resp.writeTo(out);
                if (resp.type() == ERROR) failed.incrementAndGet(); else successful.incrementAndGet();
            }
        } catch (SocketTimeoutException e) {
            timeouts.incrementAndGet();
        } catch (EOFException | SocketException e) {
            // Normal disconnect, or sockets closed during shutdown.
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        } catch (IOException e) {
            failed.incrementAndGet();
            System.err.println("[ERROR] " + e.getMessage());
        } finally {
            activeConnections.decrementAndGet();
        }
    }

    private void rejectClient(Socket socket) {
        // Read one frame so BUSY carries the client's requestId, then close.
        // Rejected clients hold no permit; only this short response task runs.
        try (socket) {
            socket.setSoTimeout(3000);
            var in = new DataInputStream(socket.getInputStream());
            var out = new DataOutputStream(socket.getOutputStream());
            Frame request = Frame.readFrom(in);
            reply(request, BUSY, "Server Overloaded - Please Retry").writeTo(out);
        } catch (IOException e) {
            // A rejected client may disconnect without sending a request.
        }
    }

    private Frame processRequest(Frame req) throws InterruptedException {
        String body = req.text();
        if (req.type() == SET && body.indexOf('=') <= 0) return reply(req, ERROR, "Format: key=value");
        if ((req.type() == STATS || req.type() == SLOW) && req.payload().length != 0)
            return reply(req, ERROR, "STATS/SLOW requires an empty payload");
        if (req.type() >= SET && req.type() <= SLOW) totalRequests.incrementAndGet();
        return switch (req.type()) {
            case SET -> {
                int split = body.indexOf('=');
                store.put(body.substring(0, split), body.substring(split + 1));
                yield reply(req, OK, "");
            }
            case GET -> {
                String val = store.get(body);
                yield val != null ? reply(req, OK, val) : reply(req, NOT_FOUND, "");
            }
            case DEL -> store.remove(body) != null ? reply(req, OK, "") : reply(req, NOT_FOUND, "");
            case STATS -> reply(req, OK, "active:" + activeConnections.get() + ",total:" + totalRequests.get());
            case SLOW -> {
                slowRequest();
                yield reply(req, OK, "SLOW done");
            }
            default -> reply(req, ERROR, "Unknown command type: " + req.type());
        };
    }

    private void slowRequest() throws InterruptedException {
        // Per-call locks, as in the lecture: no serialization between SLOW calls.
        Object slowMonitor = new Object();
        ReentrantLock slowLock = new ReentrantLock();
        if (slowMode.equals("sync")) {
            synchronized (slowMonitor) { Thread.sleep(2000); } // Pins a carrier on JDK 21.
        } else {
            slowLock.lockInterruptibly();
            try { Thread.sleep(2000); } // Virtual thread can unmount while sleeping.
            finally { slowLock.unlock(); }
        }
    }

    private void printMetrics() {
        int queued = workerPool instanceof ThreadPoolExecutor pool ? pool.getQueue().size() : 0;
        System.out.printf("[METRICS] connected=%d active=%d queued=%d platform=%d success=%d failed=%d timeouts=%d accepted=%d rejected=%d%n",
                connections.size(), activeConnections.get(), queued,
                ManagementFactory.getThreadMXBean().getThreadCount(), successful.get(), failed.get(),
                timeouts.get(), accepted.get(), rejected.get());
    }

    private synchronized void shutdown() {
        if (stopping) return;
        stopping = true;
        try { if (listener != null) listener.close(); } catch (IOException ignored) { }
        metrics.shutdownNow();
        workerPool.shutdown(); // Stop accepting tasks and allow in-flight work a short grace period.
        try {
            if (!workerPool.awaitTermination(2, TimeUnit.SECONDS)) {
                for (Socket socket : connections) {
                    try { socket.close(); } catch (IOException ignored) { }
                }
                workerPool.shutdownNow();
                workerPool.awaitTermination(3, TimeUnit.SECONDS);
            }
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
        }
        System.out.println("[STOP] Server stopped.");
    }

    private static Frame reply(Frame req, byte type, String msg) {
        return new Frame(type, req.requestId(), msg.getBytes(StandardCharsets.UTF_8));
    }
}
