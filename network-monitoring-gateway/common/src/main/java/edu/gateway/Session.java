package edu.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.nio.ByteBuffer;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.atomic.AtomicBoolean;

/** Transport mailbox: engine never performs a blocking network write. */
public abstract class Session {
    public final Protocol.Decoder decoder = new Protocol.Decoder();
    protected final ArrayBlockingQueue<ByteBuffer> outgoing = new ArrayBlockingQueue<>(256);
    protected final AtomicBoolean closed = new AtomicBoolean();
    public final long connectedAt=System.nanoTime();
    public volatile long frameStartedAt, writeStartedAt, closingAt;
    public volatile String deviceId;
    public volatile boolean closing;
    public volatile String reason="unexpected";
    public boolean send(JsonNode n) {
        if (closed.get() || closing) return false;
        try {
            if (outgoing.offer(ByteBuffer.wrap(Protocol.frame(n)))) { wakeup(); return true; }
        } catch (IOException e) { /* Bounded protocol message cannot be queued. */ }
        requestClose("output-overflow"); return false;
    }
    public void requestClose(String why) {
        if (!closing) { reason=why; closingAt=System.nanoTime(); closing=true; }
        wakeup();
    }
    protected abstract void wakeup();
    public abstract void closeNow();
    public boolean isClosed() { return closed.get(); }
}