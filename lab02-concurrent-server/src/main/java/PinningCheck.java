import java.io.*;
import java.net.*;
import java.util.ArrayList;
import java.util.concurrent.*;

/** PinningCheck [slowCalls=4] [port=6000]; use two carriers on the server for a small demo. */
public class PinningCheck {
    public static void main(String[] args) throws Exception {
        int count = args.length > 0 ? Integer.parseInt(args[0]) : 4;
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 6000;
        long start = System.nanoTime();
        try (var clients = Executors.newVirtualThreadPerTaskExecutor()) {
            var results = new ArrayList<Future<Frame>>();
            for (int i = 0; i < count; i++) {
                int id = i;
                results.add(clients.submit(() -> request(ConcurrentKvServer.SLOW, id, "", port)));
            }
            Thread.sleep(300); // Let SLOW requests reach the server before the normal GET.
            long getStart = System.nanoTime();
            Frame get = request(ConcurrentKvServer.GET, 999, "probe", port);
            if (get.type() != ConcurrentKvServer.NOT_FOUND && get.type() != ConcurrentKvServer.OK)
                throw new IOException("Unexpected GET status");
            System.out.printf("GET latency while SLOW calls run : %.1f ms%n", (System.nanoTime() - getStart) / 1e6);
            for (Future<Frame> result : results)
                if (result.get().type() != ConcurrentKvServer.OK) throw new IOException("SLOW failed");
            System.out.printf("All %d SLOW calls finished in : %.1f ms%n", count, (System.nanoTime() - start) / 1e6);
        }
    }

    private static Frame request(byte type, int id, String text, int port) throws IOException {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress("localhost", port), 3000);
            socket.setSoTimeout(30_000);
            Frame.of(type, id, text).writeTo(new DataOutputStream(socket.getOutputStream()));
            Frame response = Frame.readFrom(new DataInputStream(socket.getInputStream()));
            if (response.requestId() != id) throw new IOException("requestId mismatch");
            return response;
        }
    }
}
