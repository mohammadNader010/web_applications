import java.net.Socket;
/** Same as "nc localhost 6000": connects and sends nothing. Press Enter to disconnect. */
public class SilentClient {
    public static void main(String[] args) throws Exception {
        String host = args.length > 0 ? args[0] : "localhost";
        try (Socket s = new Socket(host, args.length > 1 ? Integer.parseInt(args[1]) : 6000)) {
            System.out.println("Connected from local port " + s.getLocalPort() + ". Sending nothing.");
            System.out.println("Press Enter to disconnect.");
            System.in.read();
        }
    }
}
