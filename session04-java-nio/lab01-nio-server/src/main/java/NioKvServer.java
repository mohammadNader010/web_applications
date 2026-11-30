import java.io.IOException;
import java.net.InetSocketAddress;
import java.nio.ByteBuffer;
import java.nio.channels.SelectionKey;
import java.nio.channels.Selector;
import java.nio.channels.ServerSocketChannel;
import java.nio.channels.SocketChannel;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.Iterator;
import java.util.Map;
import java.util.Queue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/** One main-thread Reactor; deliberately blocking SLOW is the Lab 02 experiment. */
public class NioKvServer {
    private static final int BACKLOG = 200;
    private static final int MAX_LINE = 1024; // Bytes, including the terminating LF.
    private static final Map<String, String> store = new HashMap<>();
    private static final Queue<Runnable> completions = new ConcurrentLinkedQueue<>();
    private static ExecutorService workers;

    private static final class Connection {
        final ByteBuffer input = ByteBuffer.allocate(MAX_LINE);
        ByteBuffer output;
        boolean closing;
        boolean asyncPending;
    }

    public static void main(String[] args) throws IOException {
        int port = args.length > 0 ? Integer.parseInt(args[0]) : 6000;
        try (ServerSocketChannel server = ServerSocketChannel.open();
             Selector selector = Selector.open();
             ExecutorService executor = Executors.newFixedThreadPool(4)) {
            workers = executor;
            server.bind(new InetSocketAddress(port), BACKLOG);
            server.configureBlocking(false);
            server.register(selector, SelectionKey.OP_ACCEPT);
            log("NioKvServer listening on port " + server.socket().getLocalPort());
            log("Event loop thread: " + Thread.currentThread().getName());
            try {
                while (!Thread.currentThread().isInterrupted()) {
                    selector.select();
                    Runnable completion;
                    while ((completion = completions.poll()) != null) completion.run();
                    Iterator<SelectionKey> it = selector.selectedKeys().iterator();
                    while (it.hasNext()) {
                        SelectionKey key = it.next();
                        it.remove();
                        if (!key.isValid()) continue;
                        if (key.isAcceptable()) {
                            handleAccept(server, selector);
                        } else {
                            try {
                                if (key.isReadable()) handleRead(key);
                                if (key.isValid() && key.isWritable()) handleWrite(key);
                            } catch (IOException e) {
                                log("Client error: " + e.getMessage());
                                closeClient(key);
                            }
                        }
                    }
                }
            } finally {
                workers.shutdownNow();
                for (SelectionKey key : selector.keys()) {
                    if (key.channel() instanceof SocketChannel) closeClient(key);
                }
            }
        }
    }

    private static void handleAccept(ServerSocketChannel server, Selector selector) {
        SocketChannel client = null;
        try {
            client = server.accept();
            if (client == null) return;
            client.configureBlocking(false);
            client.socket().setTcpNoDelay(true);
            client.register(selector, SelectionKey.OP_READ, new Connection());
            log("ACCEPT " + client.getRemoteAddress());
        } catch (IOException e) {
            log("ACCEPT failed: " + e.getMessage());
            if (client != null) try { client.close(); } catch (IOException ignored) { }
        }
    }

    private static void handleRead(SelectionKey key) throws IOException {
        SocketChannel client = (SocketChannel) key.channel();
        Connection state = (Connection) key.attachment();
        if (state.asyncPending || state.output != null) return; // Ignore stale readiness.
        ByteBuffer buffer = state.input;
        int n = client.read(buffer);
        if (n == -1) {
            closeClient(key); // An unfinished line at EOF is not a command.
            return;
        }
        if (n == 0) return;
        processInput(key);
    }

    private static void processInput(SelectionKey key) throws IOException {
        Connection state = (Connection) key.attachment();
        ByteBuffer buffer = state.input;
        buffer.flip();
        StringBuilder replies = new StringBuilder();
        int lineStart = buffer.position();
        for (int i = buffer.position(); i < buffer.limit(); i++) {
            if (buffer.get(i) == '\n') {
                byte[] bytes = new byte[i - lineStart];
                buffer.get(lineStart, bytes);
                String command = new String(bytes, StandardCharsets.UTF_8).trim();
                lineStart = i + 1;
                if (command.equals("SLOW_ASYNC") || command.startsWith("SLOW_ASYNC ")) {
                    String error = startAsync(key, command);
                    if (error != null) replies.append(error).append('\n');
                    else break; // Leave later pipelined commands buffered until completion.
                } else if (!command.isEmpty()) {
                    replies.append(processCommand(command)).append('\n');
                }
            }
        }
        buffer.position(lineStart);
        buffer.compact(); // Retain partial bytes, including split UTF-8 sequences.
        if (!state.asyncPending && !buffer.hasRemaining()) {
            replies.append("ERROR Line too long\n");
            state.closing = true;
        }
        if (!replies.isEmpty()) {
            appendOutput(state, replies.toString());
            // Pause reads until this batch drains: a slow reader cannot grow an output queue.
            key.interestOps(SelectionKey.OP_WRITE);
            handleWrite(key);
        } else {
            key.interestOps(state.asyncPending ? 0 : SelectionKey.OP_READ);
        }
    }

    private static void appendOutput(Connection state, String reply) {
        byte[] bytes = reply.getBytes(StandardCharsets.UTF_8);
        if (state.output == null) {
            state.output = ByteBuffer.wrap(bytes);
        } else {
            ByteBuffer combined = ByteBuffer.allocate(state.output.remaining() + bytes.length);
            combined.put(state.output).put(bytes).flip();
            state.output = combined;
        }
    }

    private static String startAsync(SelectionKey key, String command) {
        long ms;
        try {
            ms = Long.parseLong(command.substring("SLOW_ASYNC".length()).trim());
        } catch (NumberFormatException e) {
            return "ERROR Format: SLOW_ASYNC ms";
        }
        if (ms < 0) return "ERROR SLOW_ASYNC duration must be non-negative";
        Connection state = (Connection) key.attachment();
        state.asyncPending = true;
        workers.submit(() -> {
            try {
                log("SLOW_ASYNC begin " + ms + " ms");
                Thread.sleep(ms);
                completions.add(() -> {
                    if (!key.isValid()) return; // The connection may have failed meanwhile.
                    state.asyncPending = false;
                    appendOutput(state, "OK Slept " + ms + " ms (async)\n");
                    try {
                        handleWrite(key);
                    } catch (IOException e) {
                        log("Async client error: " + e.getMessage());
                        closeClient(key);
                    }
                });
                key.selector().wakeup(); // Publish before waking to avoid a lost completion.
                log("SLOW_ASYNC end " + ms + " ms");
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
            } catch (RuntimeException e) {
                log("Async worker error: " + e.getMessage());
            }
        });
        return null;
    }

    private static void handleWrite(SelectionKey key) throws IOException {
        Connection state = (Connection) key.attachment();
        if (state.output == null) return; // A completion may have already drained it.
        SocketChannel client = (SocketChannel) key.channel();
        client.write(state.output); // May return zero or consume only part of the buffer.
        if (state.output.hasRemaining()) {
            log("WRITE pending=" + state.output.remaining() + " " + client.getRemoteAddress());
            key.interestOps(SelectionKey.OP_WRITE);
        } else {
            state.output = null;
            if (state.closing) closeClient(key);
            else if (state.asyncPending) key.interestOps(0);
            else processInput(key); // Resume buffered commands before reading more bytes.
        }
    }

    private static String processCommand(String command) {
        if (command.startsWith("SET ")) {
            String[] parts = command.substring(4).split("=", 2);
            if (parts.length != 2 || parts[0].isBlank()) return "ERROR Format: SET key=value";
            store.put(parts[0], parts[1]);
            return "OK Stored";
        }
        if (command.startsWith("GET ")) {
            String value = store.get(command.substring(4));
            return value == null ? "NOT_FOUND" : "OK " + value;
        }
        if (command.startsWith("SLOW ")) {
            long ms;
            try {
                ms = Long.parseLong(command.substring(5).trim());
                if (ms < 0) return "ERROR SLOW duration must be non-negative";
            } catch (NumberFormatException e) {
                return "ERROR Format: SLOW milliseconds";
            }
            log("SLOW begin " + ms + " ms");
            try {
                Thread.sleep(ms); // Intentionally blocking: preserve the Lab 02 comparison.
            } catch (InterruptedException e) {
                Thread.currentThread().interrupt();
                return "ERROR Interrupted";
            }
            log("SLOW end " + ms + " ms");
            return "OK Slept " + ms + " ms";
        }
        return "ERROR Unknown command";
    }

    private static void closeClient(SelectionKey key) {
        key.cancel();
        SocketChannel client = (SocketChannel) key.channel();
        try { log("CLOSE " + client.getRemoteAddress()); } catch (IOException ignored) { }
        try { client.close(); } catch (IOException e) { log("CLOSE failed: " + e.getMessage()); }
    }

    private static void log(String message) {
        System.out.println("[" + Thread.currentThread().getName() + "] " + message);
    }
}
