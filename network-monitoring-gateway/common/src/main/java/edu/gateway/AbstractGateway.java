package edu.gateway;

import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;

public abstract class AbstractGateway implements Gateway {
    protected final Config config;
    protected final Statistics stats=new Statistics();
    protected final DeviceService service;
    protected final Set<Session> sessions=ConcurrentHashMap.newKeySet();
    protected volatile boolean running;
    protected AbstractGateway(Config config) { this.config=config;service=new DeviceService(config,stats); }
    public DeviceService service() { return service; }
    public Statistics statistics() { return stats; }
    public int activeSessions() { return sessions.size(); }
    protected void accepted(Session s) { sessions.add(s);stats.accepted.increment();stats.active.increment(); }
    protected void removed(Session s) { if(sessions.remove(s)) { stats.active.decrement();service.disconnected(s); } }
    protected void tick() {
        long now=System.nanoTime();service.tick(now);
        for(Session s:sessions) {
            if(s.deviceId==null && now-s.connectedAt>config.ioMs()*1_000_000) s.requestClose("registration-timeout");
            // Read volatile timestamps once: a concurrent completion resets them to zero.
            // Testing nonzero then re-reading zero would turn a completed frame into a timeout.
            long frameStarted=s.frameStartedAt, writeStarted=s.writeStartedAt;
            if(frameStarted!=0 && now-frameStarted>config.ioMs()*1_000_000) { service.protocolError(s,"FRAME_TIMEOUT"); }
            if((s.closing && now-s.closingAt>config.ioMs()*1_000_000) ||
                (writeStarted!=0 && now-writeStarted>config.ioMs()*1_000_000)) s.closeNow();
        }
    }
    protected void received(Session s,java.nio.ByteBuffer bytes) throws java.io.IOException {
        if(!s.decoder.incomplete()) s.frameStartedAt=System.nanoTime();
        s.decoder.accept(bytes,p->{ s.frameStartedAt=0;service.receive(s,p); });
        if(!s.decoder.incomplete()) s.frameStartedAt=0;
        else if(s.frameStartedAt==0) s.frameStartedAt=System.nanoTime();
    }
}