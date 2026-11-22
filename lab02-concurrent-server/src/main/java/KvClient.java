import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.Locale;

/** One request, or --interactive [host] [port] to retain a connection for STATS checks. */
public class KvClient {
    public static void main(String[] args) throws IOException {
        boolean interactive = args.length > 0 && args[0].equals("--interactive");
        if (args.length == 0) {
            usage();
            return;
        }
        boolean stats = args[0].equalsIgnoreCase("STATS") || args[0].equalsIgnoreCase("SLOW");
        if (!interactive && !stats && args.length < 2) {
            usage();
            return;
        }
        int hostIndex = interactive || stats ? 1 : 2;
        String host = args.length > hostIndex ? args[hostIndex] : "localhost";
        int port = args.length > hostIndex + 1 ? Integer.parseInt(args[hostIndex + 1]) : 6000;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(10_000);
            var in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            var out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            if (!interactive) {
                send(args[0], stats ? "" : args[1], 1, in, out);
                return;
            }
            System.out.println("Connected. Commands: STATS, SLOW, SET key=value, GET key, DEL key, QUIT.");
            System.out.println("Server closes an idle connection after 15 seconds. Ctrl+C disconnects.");
            var console = new BufferedReader(new InputStreamReader(System.in, StandardCharsets.UTF_8));
            int requestId = 0;
            String line;
            while ((line = console.readLine()) != null) {
                line = line.strip();
                if (line.isEmpty()) continue;
                if (line.equalsIgnoreCase("QUIT")) break;
                String[] command = line.split("\\s+", 2);
                try {
                    send(command[0], command.length > 1 ? command[1] : "", ++requestId, in, out);
                } catch (IllegalArgumentException e) {
                    System.out.println(e.getMessage());
                }
            }
        }
    }

    private static void send(String command, String body, int id,
                             DataInputStream in, DataOutputStream out) throws IOException {
        byte type = switch (command.toUpperCase(Locale.ROOT)) {
            case "SET" -> 0x01;
            case "GET" -> 0x02;
            case "DEL" -> 0x03;
            case "STATS" -> 0x04;
            case "SLOW" -> 0x05;
            default -> throw new IllegalArgumentException("Expected SET, GET, DEL, STATS or SLOW");
        };
        if ((type == 0x04 || type == 0x05) && !body.isEmpty()) {
            throw new IllegalArgumentException("STATS/SLOW takes no payload");
        }
        Frame.of(type, id, body).writeTo(out);
        Frame response = Frame.readFrom(in);
        if (response.requestId() != id) throw new IOException("Response requestId mismatch");
        String status = switch (response.type()) {
            case 0x10 -> "OK";
            case 0x11 -> "NOT_FOUND";
            case 0x13 -> "BUSY";
            default -> "ERROR";
        };
        System.out.println(status + " " + response.text());
    }

    private static void usage() {
        System.out.println("KvClient SET|GET|DEL body [host] [port]");
        System.out.println("KvClient STATS|SLOW [host] [port]");
        System.out.println("KvClient --interactive [host] [port]");
    }
}
