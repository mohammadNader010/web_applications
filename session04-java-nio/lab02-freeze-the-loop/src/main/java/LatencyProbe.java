import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** java LatencyProbe [requests=200] [host=localhost] [port=6000]; 200ms between replies and the next GET. */
public class LatencyProbe {
    public static void main(String[] args) throws Exception {
        int requests = args.length > 0 ? Integer.parseInt(args[0]) : 200;
        String host = args.length > 1 ? args[1] : "localhost";
        int port = args.length > 2 ? Integer.parseInt(args[2]) : 6000;
        if (requests <= 0) throw new IllegalArgumentException("requests must be positive");
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(30_000);
            socket.setTcpNoDelay(true);
            var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            var out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
            out.println("SET probe=alive");
            if (!"OK Stored".equals(in.readLine())) throw new IllegalStateException("Probe SET failed");
            for (int i = 1; i <= requests; i++) {
                long start = System.nanoTime();
                out.println("GET probe");
                String reply = in.readLine();
                double ms = (System.nanoTime() - start) / 1e6;
                if (!"OK alive".equals(reply)) throw new IllegalStateException("Unexpected probe reply: " + reply);
                String mark = ms >= 500 ? "   <-- FROZEN: the event loop was blocked" : "";
                System.out.printf("[PROBE] #%03d %8.3f ms %s%s%n", i, ms, reply, mark);
                Thread.sleep(200);
            }
        }
    }
}
