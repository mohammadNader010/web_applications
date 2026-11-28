package edu.gateway;

import org.junit.jupiter.api.Test;
import java.nio.ByteBuffer;
import java.util.concurrent.*;
import static org.junit.jupiter.api.Assertions.*;

/** Regression for the monitor/decoder race observed in the 500-device benchmark. */
class DeadlineRaceTest {
    private static final class LocalGateway extends AbstractGateway {
        LocalGateway() { super(new Config("localhost",0,60000,60000,60000)); }
        public void start() { }
        public int port() { return 0; }
        public void close() { }
    }
    private static final class LocalSession extends Session {
        protected void wakeup() { }
        public void closeNow() { closed.set(true); }
    }
    @Test void concurrentFrameCompletionAndTimeoutScan() throws Exception {
        LocalGateway g=new LocalGateway();LocalSession s=new LocalSession();g.accepted(s);
        g.received(s,ByteBuffer.wrap(Protocol.frame(Protocol.message("REGISTER","race").put("deviceName","Race test"))));
        byte[] heartbeat=Protocol.frame(Protocol.message("HEARTBEAT","race").put("timestamp",1));
        try(ExecutorService monitor=Executors.newSingleThreadExecutor()) {
            Future<?> checks=monitor.submit(()->{for(int i=0;i<50000;i++) g.tick();});
            for(int i=0;i<50000;i++) {
                s.writeStartedAt=System.nanoTime(); // Also exercise the zero-reset write deadline.
                g.received(s,ByteBuffer.wrap(heartbeat));s.writeStartedAt=0;
            }
            checks.get(10,TimeUnit.SECONDS);
        }
        assertEquals(0,g.statistics().snapshot().errors());assertFalse(s.closing);assertFalse(s.isClosed());
        assertEquals(50001,g.statistics().snapshot().received());
    }
}
