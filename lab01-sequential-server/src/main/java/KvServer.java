import java.io.*;
import java.net.*;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Map;
public class KvServer {
    static final byte SET = 0x01, GET = 0x02, DEL = 0x03;
    static final byte OK = 0x10, NOT_FOUND = 0x11, ERROR = 0x12;
    private final Map<String, String> store = new HashMap<>();
    public static void main(String[] args) throws IOException {
        new KvServer().start(args.length > 0 ? Integer.parseInt(args[0]) : 6000);
    }
    void start(int port) throws IOException {
        try (ServerSocket server = new ServerSocket()) {
            server.setReuseAddress(true);
            server.bind(new InetSocketAddress("0.0.0.0", port), 50);
            System.out.println("KV server listening on " + port);
            while (true) {
                try (Socket s = server.accept()) {
                    s.setSoTimeout(30_000);      // idle timeout
                    s.setTcpNoDelay(true);       // request-response protocol
                    System.out.println("Client: " + s.getRemoteSocketAddress());
                    serve(s);
                } catch (EOFException e) {
                    System.out.println("Client closed connection");
                } catch (SocketTimeoutException e) {
                    System.out.println("Idle client disconnected");
                } catch (IOException e) {
                    System.out.println("Connection error: " + e.getMessage());
                }
            }
        }
    }
    void serve(Socket s) throws IOException {
        var in = new DataInputStream(new BufferedInputStream(s.getInputStream()));
        var out = new DataOutputStream(new BufferedOutputStream(s.getOutputStream()));
        while (true) {
            Frame request = Frame.readFrom(in);
            handle(request).writeTo(out);
        }
    }
    Frame handle(Frame req) {
        String body = req.text();
        return switch (req.type()) {
            case SET -> {
                int i = body.indexOf('=');
                if (i <= 0) yield reply(req, ERROR, "format: key=value");
                store.put(body.substring(0, i), body.substring(i + 1));
                yield reply(req, OK, "");
            }
            case GET -> store.containsKey(body)
            ? reply(req, OK, store.get(body))
            : reply(req, NOT_FOUND, "");
            case DEL -> store.remove(body) != null
            ? reply(req, OK, "")
            : reply(req, NOT_FOUND, "");
            default -> reply(req, ERROR, "unknown type " + req.type());
        };
    }
    static Frame reply(Frame req, byte type, String msg) {
        return new Frame(type, req.requestId(), msg.getBytes(StandardCharsets.UTF_8));
    }
}
