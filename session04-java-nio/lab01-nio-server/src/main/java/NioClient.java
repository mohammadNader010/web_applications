import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;

/** java NioClient [host=localhost] [port=6000] */
public class NioClient {
    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 6000;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(30_000);
            socket.setTcpNoDelay(true);
            var in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));
            var out = new PrintWriter(socket.getOutputStream(), true, StandardCharsets.UTF_8);
            var console = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            System.out.println("--> Connected to " + host + ":" + port + " from local port " + socket.getLocalPort());
            System.out.println("--> Commands: SET key=value | GET key | SLOW ms | SLOW_ASYNC ms | QUIT");
            while (true) {
                System.out.print("> ");
                System.out.flush();
                String line = console.readLine();
                if (line == null || line.trim().equalsIgnoreCase("QUIT")) break;
                if (line.isBlank()) continue;
                long start = System.nanoTime();
                out.println(line.trim());
                String reply = in.readLine();
                if (reply == null) {
                    System.out.println("--> Server closed the connection");
                    break;
                }
                System.out.printf("%s   (%.3f ms)%n", reply, (System.nanoTime() - start) / 1e6);
            }
        }
        System.out.println("--> Bye");
    }
}
