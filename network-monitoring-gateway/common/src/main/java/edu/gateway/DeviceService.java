package edu.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.IOException;
import java.time.Instant;
import java.util.*;

/** All domain transitions share one short monitor; send() only enqueues bytes. */
public final class DeviceService {
    public enum State { ONLINE, OFFLINE, DISCONNECTED }
    public record Metrics(double cpuUsage, double memoryUsage, long bytesReceived, long bytesSent) { }
    public record DeviceInfo(String id, String name, State state, long lastHeartbeatEpochMs,
                             Metrics metrics, String disconnectReason) { }
    public record Alert(String deviceId, String severity, String message, Instant at) { }
    public record Command(String id, String deviceId, String command, String status, String detail, long deadline) { }
    private static final class Device {
        String id,name,reason=""; State state=State.ONLINE; Session owner;
        long heartbeat=System.nanoTime(), epoch=System.currentTimeMillis(); Metrics metrics;
        Device(String id,String name,Session owner) { this.id=id;this.name=name;this.owner=owner; }
        DeviceInfo view() { return new DeviceInfo(id,name,state,epoch,metrics,reason); }
    }
    private final Map<String,Device> devices=new LinkedHashMap<>();
    private final LinkedHashMap<String,Command> commands=new LinkedHashMap<>();
    private final ArrayDeque<Alert> alerts=new ArrayDeque<>();
    private final ArrayDeque<Long> ackLatencies=new ArrayDeque<>();
    private final Statistics stats;
    private final Config config;
    public DeviceService(Config config, Statistics stats) { this.config=config;this.stats=stats; }
    public synchronized List<DeviceInfo> devices() { return devices.values().stream().map(Device::view).toList(); }
    public synchronized List<Alert> alerts() { return List.copyOf(alerts); }
    public synchronized List<Long> drainAckLatencies() { List<Long> result=List.copyOf(ackLatencies);ackLatencies.clear();return result; }
    public synchronized List<Command> commands() { return List.copyOf(commands.values()); }
    public synchronized DeviceInfo device(String id) { Device d=devices.get(id);return d==null?null:d.view(); }
    private static String text(JsonNode n,String field,int max) {
        JsonNode v=n.get(field);
        if (v==null || !v.isTextual() || v.asText().isBlank() || v.asText().length()>max)
            throw new IllegalArgumentException("Invalid " + field);
        return v.asText();
    }
    private static long integer(JsonNode n,String key) {
        JsonNode v=n.get(key);
        if (v==null || !v.isIntegralNumber() || !v.canConvertToLong() || v.longValue()<0)
            throw new IllegalArgumentException("Invalid " + key);
        return v.longValue();
    }
    private static double percentage(JsonNode n,String key) {
        JsonNode v=n.get(key); double x=v==null?Double.NaN:v.asDouble();
        if (v==null || !v.isNumber() || !Double.isFinite(x) || x<0 || x>100)
            throw new IllegalArgumentException("Invalid " + key);
        return x;
    }
    public synchronized void receive(Session s,byte[] payload) {
        if (s.closing || s.isClosed()) return;
        stats.received.increment();
        try {
            JsonNode n=Protocol.parse(payload);
            String type=text(n,"type",32), id=text(n,"deviceId",64);
            if (!id.matches("[A-Za-z0-9][A-Za-z0-9_-]{0,63}")) throw new IllegalArgumentException("Invalid deviceId");
            if (type.equals("REGISTER")) {
                String name=text(n,"deviceName",128);
                if (s.deviceId!=null) throw new IllegalArgumentException("Already registered");
                Device old=devices.get(id);
                if (old!=null && old.owner!=null) throw new IllegalArgumentException("Device ID already connected");
                if (old==null && devices.size()>=10000) throw new IllegalArgumentException("Registry full");
                devices.put(id,new Device(id,name,s)); s.deviceId=id;
                s.send(Protocol.message("REGISTER_ACK",id).put("status","SUCCESS"));return;
            }
            Device d=devices.get(id);
            if (d==null || d.owner!=s || !id.equals(s.deviceId)) throw new IllegalArgumentException("Registration/connection mismatch");
            switch (type) {
                case "HEARTBEAT" -> {
                    integer(n,"timestamp");d.heartbeat=System.nanoTime();d.epoch=System.currentTimeMillis();d.state=State.ONLINE;
                }
                case "METRIC" -> d.metrics=new Metrics(percentage(n,"cpuUsage"),percentage(n,"memoryUsage"),integer(n,"bytesReceived"),integer(n,"bytesSent"));
                case "ALERT" -> {
                    String severity=text(n,"severity",16), message=text(n,"message",2048);
                    if (!Set.of("INFO","WARNING","CRITICAL").contains(severity)) throw new IllegalArgumentException("Invalid severity");
                    alert(id,severity,message);
                }
                case "ACK" -> {
                    String commandId=text(n,"commandId",64), status=text(n,"status",16);
                    if (!Set.of("SUCCESS","FAILED").contains(status)) throw new IllegalArgumentException("Invalid ACK status");
                    Command c=commands.get(commandId);
                    if(c==null || !c.deviceId.equals(id) || !c.status.equals("PENDING")) throw new IllegalArgumentException("Unknown or completed command");
                    if(System.nanoTime()>=c.deadline) {
                        commands.put(commandId,new Command(c.id,id,c.command,"TIMEOUT","ACK deadline exceeded",c.deadline));
                        throw new IllegalArgumentException("Late ACK");
                    }
                    String detail=n.has("detail")?text(n,"detail",2048):"";
                    if(ackLatencies.size()==10000) ackLatencies.removeFirst();
                    ackLatencies.addLast(System.nanoTime()-(c.deadline-config.commandMs()*1_000_000));
                    commands.put(commandId,new Command(c.id,id,c.command,status,detail,c.deadline));
                }
                case "DISCONNECT" -> s.requestClose("explicit");
                default -> throw new IllegalArgumentException("Unsupported device message: " + type);
            }
        } catch(IOException | IllegalArgumentException e) { protocolError(s,"INVALID_MESSAGE"); }
    }
    public synchronized void protocolError(Session s,String code) {
        if(s.closing || s.isClosed()) return;
        stats.errors.increment();s.send(Protocol.message("ERROR",s.deviceId).put("code",code).put("message","Invalid protocol message; connection closing"));
        s.requestClose("protocol-error");
    }
    private void alert(String id,String severity,String message) {
        if(alerts.size()==1000) alerts.removeFirst();alerts.addLast(new Alert(id,severity,message,Instant.now()));
    }
    public synchronized void disconnected(Session s) {
        if (s.deviceId==null) return;
        Device d=devices.get(s.deviceId);
        if(d==null || d.owner!=s) return;
        d.owner=null;d.state=State.DISCONNECTED;d.reason=s.reason;stats.disconnected.increment();
        alert(d.id,"WARNING","Connection closed: " + s.reason);
        commands.replaceAll((id,c)->c.deviceId.equals(d.id)&&c.status.equals("PENDING")?
            new Command(c.id,c.deviceId,c.command,"DISCONNECTED",s.reason,c.deadline):c);
    }
    public synchronized String command(String id,String operation) {
        if(!Set.of("GET_STATUS","RESTART_SIMULATION").contains(operation)) throw new IllegalArgumentException("Unsupported command");
        Device d=devices.get(id);
        if(d==null || d.owner==null || d.owner.closing || d.state!=State.ONLINE) throw new IllegalArgumentException("Device is not online");
        if(commands.size()>=1000) {
            String done=commands.values().stream().filter(c->!c.status.equals("PENDING")).map(Command::id).findFirst().orElse(null);
            if(done==null) throw new IllegalArgumentException("Command history full");commands.remove(done);
        }
        if(commands.values().stream().filter(c->c.status.equals("PENDING")).count()>=1000) throw new IllegalArgumentException("Too many pending commands");
        String commandId="CMD-"+UUID.randomUUID();
        Command c=new Command(commandId,id,operation,"PENDING","",System.nanoTime()+config.commandMs()*1_000_000);
        commands.put(commandId,c);
        if(!d.owner.send(Protocol.message("COMMAND",id).put("commandId",commandId).put("command",operation)))
            commands.put(commandId,new Command(commandId,id,operation,"DISCONNECTED","Send rejected",c.deadline));
        return commandId;
    }
    public synchronized void tick(long now) {
        for(Device d:devices.values()) if(d.owner!=null && d.state==State.ONLINE && now-d.heartbeat>=config.heartbeatMs()*1_000_000) {
            d.state=State.OFFLINE;alert(d.id,"WARNING","Heartbeat timeout");
        }
        commands.replaceAll((id,c)->c.status.equals("PENDING")&&now>=c.deadline?
            new Command(c.id,c.deviceId,c.command,"TIMEOUT","ACK deadline exceeded",c.deadline):c);
    }
}