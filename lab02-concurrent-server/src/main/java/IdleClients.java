import java.io.*;
import java.net.*;
import java.util.ArrayList;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicIntegerArray;

/** IdleClients [count=200] [seconds=60] [port=6000]. Ctrl+C closes all sockets. */
public class IdleClients {
    public static void main(String[] args) throws Exception {
        int count = args.length > 0 ? Integer.parseInt(args[0]) : 200;
        int seconds = args.length > 1 ? Integer.parseInt(args[1]) : 60;
        int port = args.length > 2 ? Integer.parseInt(args[2]) : 6000;
        var sockets = new ArrayList<Socket>();
        var states = new AtomicIntegerArray(count); // 0=waiting, 1=served, 2=closed/failed
        var clients = Executors.newVirtualThreadPerTaskExecutor();
        Thread cleanup = new Thread(() -> {
            synchronized (sockets) {
                for (Socket socket : sockets) try { socket.close(); } catch (IOException ignored) { }
            }
            clients.shutdownNow();
        });
        Runtime.getRuntime().addShutdownHook(cleanup);
        try {
            for (int i = 0; i < count; i++) {
                int id = i;
                Socket socket = new Socket();
                try {
                    socket.connect(new InetSocketAddress("localhost", port), 3000);
                    socket.setSoTimeout(120_000); // Bounded read; no resending after partial-frame timeouts.
                    synchronized (sockets) { sockets.add(socket); }
                    clients.submit(() -> keepAlive(socket, id, states));
                } catch (IOException e) { socket.close(); states.set(id, 2); }
            }
            for (int elapsed = 0; elapsed < seconds; elapsed += 3) {
                int served = 0, waiting = 0;
                for (int i = 0; i < count; i++) {
                    if (states.get(i) == 1) served++;
                    else if (states.get(i) == 0) waiting++;
                }
                System.out.printf("[IDLE] connected=%d served=%d waiting=%d closed/failed=%d%n",
                        served + waiting, served, waiting, count - served - waiting);
                Thread.sleep(Math.min(3, seconds - elapsed) * 1000L);
            }
        } finally {
            cleanup.run();
            Runtime.getRuntime().removeShutdownHook(cleanup);
        }
    }

    private static void keepAlive(Socket socket, int id, AtomicIntegerArray states) {
        try (socket) {
            var in = new DataInputStream(socket.getInputStream());
            var out = new DataOutputStream(socket.getOutputStream());
            while (!Thread.currentThread().isInterrupted()) {
                Frame.of(ConcurrentKvServer.GET, id, "keepalive").writeTo(out);
                Frame response = Frame.readFrom(in);
                if (response.requestId() != id || (response.type() != ConcurrentKvServer.NOT_FOUND && response.type() != ConcurrentKvServer.OK))
                    throw new IOException("Unexpected keep-alive response: " + response.type());
                states.set(id, 1); // Has received a reply; still mostly waiting between requests.
                Thread.sleep(3000);
            }
        } catch (InterruptedException e) { Thread.currentThread().interrupt(); }
        catch (IOException e) { states.set(id, 2); }
    }
}
