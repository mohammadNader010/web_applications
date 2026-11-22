import java.io.*;
import java.net.*;

/** Usage: KvClient SET key=value [host] [port], or GET/DEL key. */
public class KvClient {
    public static void main(String[] args) throws IOException {
        if (args.length < 2) {
            System.out.println("Usage: KvClient SET|GET|DEL body [host] [port]");
            return;
        }
        byte type = switch (args[0].toUpperCase(java.util.Locale.ROOT)) {
            case "SET" -> 0x01;
            case "GET" -> 0x02;
            case "DEL" -> 0x03;
            default -> throw new IllegalArgumentException("Expected SET, GET or DEL");
        };
        String host = args.length > 2 ? args[2] : "localhost";
        int port = args.length > 3 ? Integer.parseInt(args[3]) : 6000;
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(host, port), 3000);
            socket.setSoTimeout(3000);
            var in = new DataInputStream(new BufferedInputStream(socket.getInputStream()));
            var out = new DataOutputStream(new BufferedOutputStream(socket.getOutputStream()));
            Frame.of(type, 1, args[1]).writeTo(out);
            Frame response = Frame.readFrom(in);
            String status = switch (response.type()) {
                case 0x10 -> "OK";
                case 0x11 -> "NOT_FOUND";
                default -> "ERROR";
            };
            System.out.println(status + " " + response.text());
        }
    }
}
