/** java VirtualKvServer [plain|sync|lock|admission|challenge] [port] */
public class VirtualKvServer {
    public static void main(String[] args) throws Exception {
        String mode = args.length > 0 ? args[0] : "plain";
        if (!mode.equals("plain") && !mode.equals("sync") && !mode.equals("lock") && !mode.equals("admission") && !mode.equals("challenge"))
            throw new IllegalArgumentException("Expected plain, sync, lock, admission or challenge");
        int port = args.length > 1 ? Integer.parseInt(args[1]) : 6000;
        int capacity = mode.equals("challenge") ? 50 : mode.equals("admission") ? 100 : 0;
        new ConcurrentKvServer(true, capacity, mode.equals("sync") ? "sync" : "lock").start(port);
    }
}
