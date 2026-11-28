package edu.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import org.junit.jupiter.params.ParameterizedTest;
import org.junit.jupiter.params.provider.ValueSource;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.function.BooleanSupplier;
import static org.junit.jupiter.api.Assertions.*;

/** Every scenario uses real TCP sockets against each production transport. */
class ConformanceTest {
    static Gateway create(String mode,Config c) { return switch(mode) {
        case "platform" -> new BlockingGateway(c,false);
        case "virtual" -> new BlockingGateway(c,true);
        case "nio" -> new NioGateway(c);
        default -> throw new IllegalArgumentException(mode);
    }; }
    static Gateway gateway(String mode) throws Exception {
        Gateway g=create(mode,new Config("127.0.0.1",0,250,200,1000));g.start();return g;
    }
    static void until(BooleanSupplier condition) throws Exception {
        long deadline=System.nanoTime()+TimeUnit.SECONDS.toNanos(5);
        while(!condition.getAsBoolean()) { if(System.nanoTime()>deadline) fail("Condition timed out");Thread.sleep(5); }
    }
    static final class Client implements AutoCloseable {
        final Socket socket=new Socket();
        final String id;
        Client(Gateway g,String id) throws Exception { this.id=id;socket.connect(new InetSocketAddress("127.0.0.1",g.port()),2000);socket.setSoTimeout(5000);socket.setTcpNoDelay(true); }
        void send(JsonNode n) throws Exception { Protocol.write(socket.getOutputStream(),n); }
        JsonNode read() throws Exception { return Protocol.read(socket.getInputStream()); }
        void register() throws Exception { send(Protocol.message("REGISTER",id).put("deviceName","Test device"));assertEquals("REGISTER_ACK",read().path("type").asText()); }
        void heartbeat() throws Exception { send(Protocol.message("HEARTBEAT",id).put("timestamp",Instant.now().getEpochSecond())); }
        public void close() throws IOException { socket.close(); }
    }
    static DeviceService.Command command(Gateway g,String id) {
        return g.service().commands().stream().filter(c->c.id().equals(id)).findFirst().orElseThrow();
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void lifecycleMetricsAlertsCommandsAndStatistics(String mode) throws Exception {
        try(Gateway g=gateway(mode);Client c=new Client(g,"NODE-1")) {
            c.register();assertEquals(DeviceService.State.ONLINE,g.service().device(c.id).state());
            c.heartbeat();
            c.send(Protocol.message("METRIC",c.id).put("cpuUsage",67.5).put("memoryUsage",72.1).put("bytesReceived",102400).put("bytesSent",51200));
            c.send(Protocol.message("ALERT",c.id).put("severity","WARNING").put("message","High simulated CPU"));
            until(()->g.service().alerts().size()==1);
            assertEquals(67.5,g.service().device(c.id).metrics().cpuUsage());
            String cmd=g.service().command(c.id,"GET_STATUS");
            JsonNode request=c.read();assertEquals(cmd,request.path("commandId").asText());
            c.send(Protocol.message("ACK",c.id).put("commandId",cmd).put("status","SUCCESS").put("detail","ONLINE"));
            until(()->command(g,cmd).status().equals("SUCCESS"));
            String timeout=g.service().command(c.id,"RESTART_SIMULATION");assertEquals(timeout,c.read().path("commandId").asText());
            until(()->command(g,timeout).status().equals("TIMEOUT"));
            until(()->g.service().device(c.id).state()==DeviceService.State.OFFLINE);
            assertEquals(1,g.statistics().snapshot().active());
            assertThrows(IllegalArgumentException.class,()->g.service().command(c.id,"GET_STATUS"));
            c.heartbeat();until(()->g.service().device(c.id).state()==DeviceService.State.ONLINE);
            c.send(Protocol.message("DISCONNECT",c.id));assertNull(c.read());
            until(()->g.activeSessions()==0);
            assertEquals("explicit",g.service().device(c.id).disconnectReason());
            Statistics.Snapshot s=g.statistics().snapshot();
            assertEquals(1,s.accepted());assertEquals(0,s.active());assertEquals(7,s.received());assertEquals(3,s.sent());assertEquals(1,s.disconnected());assertEquals(0,s.errors());
            for(String line:List.of("help","devices","devices online","devices offline","device NODE-1","metrics NODE-1","alerts","commands","stats")) assertFalse(Console.execute(g,line).startsWith("ERROR"));
        }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void duplicateReconnectAndOwnership(String mode) throws Exception {
        try(Gateway g=gateway(mode)) {
            try(Client original=new Client(g,"same")) {
                original.register();
                try(Client duplicate=new Client(g,"same")) {
                    duplicate.send(Protocol.message("REGISTER","same").put("deviceName","duplicate"));assertEquals("ERROR",duplicate.read().path("type").asText());assertNull(duplicate.read());
                }
                assertEquals(DeviceService.State.ONLINE,g.service().device("same").state());
                String pending=g.service().command("same","GET_STATUS");original.read();original.socket.close();
                until(()->command(g,pending).status().equals("DISCONNECTED"));
            }
            until(()->g.activeSessions()==0);
            try(Client replacement=new Client(g,"same")) { replacement.register();replacement.heartbeat();until(()->g.service().device("same").state()==DeviceService.State.ONLINE); }
            until(()->g.activeSessions()==0);assertEquals(2,g.statistics().snapshot().disconnected());assertEquals(1,g.statistics().snapshot().errors());
        }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void invalidMessagesAndLengths(String mode) throws Exception {
        try(Gateway g=gateway(mode)) {
            List<JsonNode> invalid=List.of(
                Protocol.message("REGISTER","bad id").put("deviceName","x"),
                Protocol.message("REGISTER","id"),
                Protocol.message("HEARTBEAT","id").put("timestamp",1),
                Protocol.message("REGISTER_ACK","id"));
            for(JsonNode n:invalid) try(Client c=new Client(g,"id")) {
                c.send(n);assertEquals("ERROR",c.read().path("type").asText());assertNull(c.read());
            }
            for(int length:new int[]{0,-10,Protocol.MAX_FRAME+1,Integer.MAX_VALUE}) try(Client c=new Client(g,"id")) {
                c.socket.getOutputStream().write(ByteBuffer.allocate(4).putInt(length).array());assertEquals("ERROR",c.read().path("type").asText());assertNull(c.read());
            }
            for(String json:List.of("{bad","[]","{\"type\":\"REGISTER\",\"type\":\"ACK\"}")) try(Client c=new Client(g,"id")) {
                byte[] b=json.getBytes(StandardCharsets.UTF_8);c.socket.getOutputStream().write(ByteBuffer.allocate(b.length+4).putInt(b.length).put(b).array());assertEquals("ERROR",c.read().path("type").asText());assertNull(c.read());
            }
            until(()->g.activeSessions()==0);assertEquals(11,g.statistics().snapshot().errors());assertEquals(11,g.statistics().snapshot().accepted());assertEquals(0,g.statistics().snapshot().disconnected());
        }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void validationPreservesLatestMetricsAndRejectsSpoofing(String mode) throws Exception {
        try(Gateway g=gateway(mode)) {
            List<JsonNode> bad=List.of(
                Protocol.message("METRIC","id").put("cpuUsage",101).put("memoryUsage",20).put("bytesReceived",0).put("bytesSent",0),
                Protocol.message("METRIC","id").put("cpuUsage","20").put("memoryUsage",20).put("bytesReceived",0).put("bytesSent",0),
                Protocol.message("METRIC","id").put("cpuUsage",20).put("memoryUsage",-1).put("bytesReceived",0).put("bytesSent",0),
                Protocol.message("METRIC","id").put("cpuUsage",20).put("memoryUsage",20).put("bytesReceived",0.5).put("bytesSent",0),
                Protocol.message("METRIC","id").put("cpuUsage",20).put("memoryUsage",20).put("bytesReceived",0).put("bytesSent",-1),
                Protocol.message("HEARTBEAT","other").put("timestamp",1),
                Protocol.message("ACK","id").put("commandId","unknown").put("status","SUCCESS"),
                Protocol.message("ALERT","id").put("severity","INVALID").put("message","x"),
                Protocol.message("HEARTBEAT","id").put("timestamp",-1),
                Protocol.message("REGISTER","id").put("deviceName","again"));
            for(JsonNode n:bad) {
                until(()->g.activeSessions()==0);
                try(Client c=new Client(g,"id")) {
                    c.register();c.send(Protocol.message("METRIC","id").put("cpuUsage",15).put("memoryUsage",25).put("bytesReceived",5).put("bytesSent",6));
                    c.send(n);assertEquals("ERROR",c.read().path("type").asText());assertNull(c.read());
                    assertEquals(15,g.service().device("id").metrics().cpuUsage());
                }
            }
            until(()->g.activeSessions()==0);assertEquals(bad.size(),g.statistics().snapshot().errors());
        }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void fragmentedCoalescedLargeAndIncompleteFrames(String mode) throws Exception {
        try(Gateway g=gateway(mode)) {
            try(Client c=new Client(g,"split")) {
                byte[] frame=Protocol.frame(Protocol.message("REGISTER",c.id).put("deviceName","اختبار").put("extension","ش".repeat(20000)));
                OutputStream out=c.socket.getOutputStream();
                for(int i=0;i<4;i++) { out.write(frame,i,1);out.flush(); }
                out.write(frame,4,frame.length-4);assertEquals("REGISTER_ACK",c.read().path("type").asText());
                byte[] beat=Protocol.frame(Protocol.message("HEARTBEAT",c.id).put("timestamp",1));
                out.write(ByteBuffer.allocate(beat.length*3).put(beat).put(beat).put(beat).array());
                until(()->g.statistics().snapshot().received()==4);
                out.write(new byte[]{0,0,0,20,'{'});out.flush();c.socket.shutdownOutput();
                assertEquals("ERROR",c.read().path("type").asText());assertNull(c.read());
            }
            try(Client c=new Client(g,"partial-header")) {
                c.socket.getOutputStream().write(new byte[]{0,0});c.socket.shutdownOutput();assertEquals("ERROR",c.read().path("type").asText());assertNull(c.read());
            }
        }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void concurrentClientsAndShutdown(String mode) throws Exception {
        Gateway g=gateway(mode);
        try(ExecutorService workers=Executors.newVirtualThreadPerTaskExecutor()) {
            List<Client> clients=new CopyOnWriteArrayList<>();List<Future<?>> futures=new ArrayList<>();
            for(int i=0;i<50;i++) { final String id="D-"+i;futures.add(workers.submit(()->{try { Client c=new Client(g,id);clients.add(c);c.register();c.heartbeat(); }catch(Exception e) { throw new RuntimeException(e); }})); }
            for(Future<?> f:futures) f.get(10,TimeUnit.SECONDS);
            assertEquals(50,g.activeSessions());assertEquals(50,g.service().devices().size());assertEquals(50,g.statistics().snapshot().accepted());
            g.close();g.close();assertEquals(0,g.activeSessions());assertEquals(0,g.statistics().snapshot().active());assertEquals(50,g.statistics().snapshot().disconnected());
            for(Client c:clients) { assertNull(c.read());c.close(); }
            until(()->Thread.getAllStackTraces().keySet().stream().noneMatch(t->t.isAlive() &&
                (t.getName().equals("acceptor") || t.getName().equals("heartbeat-monitor") ||
                 t.getName().equals("nio-event-loop") || t.getName().startsWith("device-"))));
            try(ServerSocket reused=new ServerSocket()) { reused.setReuseAddress(true);reused.bind(new InetSocketAddress("127.0.0.1",g.port())); }
        } finally { g.close(); }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void registrationAndFrameDeadlines(String mode) throws Exception {
        try(Gateway g=create(mode,new Config("127.0.0.1",0,5000,500,200))) {
            g.start();try(Client silent=new Client(g,"silent")) { assertNull(silent.read()); }
            try(Client partial=new Client(g,"partial")) {
                partial.register();partial.socket.getOutputStream().write(new byte[]{0,0});partial.socket.getOutputStream().flush();
                assertEquals("ERROR",partial.read().path("type").asText());assertNull(partial.read());
            }
            until(()->g.activeSessions()==0);assertEquals(1,g.statistics().snapshot().errors());
        }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void slowReaderBackpressurePreservesQueuedFrames(String mode) throws Exception {
        try(Gateway g=create(mode,new Config("127.0.0.1",0,30000,20000,10000,1024))) {
            g.start();try(Client c=new Client(g,"D".repeat(64))) {
                c.socket.setReceiveBufferSize(1024);c.register();
                List<String> expected=new ArrayList<>();
                for(int i=0;i<250;i++) expected.add(g.service().command(c.id,"GET_STATUS"));
                if(g instanceof NioGateway nio) until(()->nio.partialWrites.sum()>0);
                for(String id:expected) {
                    JsonNode n=c.read();assertEquals(id,n.path("commandId").asText());
                    c.send(Protocol.message("ACK",c.id).put("commandId",id).put("status","SUCCESS"));
                }
                until(()->g.service().commands().stream().allMatch(x->x.status().equals("SUCCESS")));
                assertEquals(251,g.statistics().snapshot().sent());assertEquals(0,g.statistics().snapshot().errors());
            }
        }
    }
    @ParameterizedTest @ValueSource(strings={"platform","virtual","nio"})
    void actualSimulatorCommandsFaultReconnectAndCleanStop(String mode) throws Exception {
        try(Gateway g=create(mode,new Config("127.0.0.1",0,3000,2000,2000))) {
            g.start();
            SimulatorConfig c=new SimulatorConfig("127.0.0.1",g.port(),3,30,40,0,80,2400,42,900,0,0);
            try(DeviceSimulator simulator=new DeviceSimulator(c)) {
                simulator.start();until(()->g.service().devices().size()==3 && g.service().devices().stream().allMatch(d->d.metrics()!=null));
                String status=g.service().command("NODE-001","GET_STATUS");until(()->command(g,status).status().equals("SUCCESS"));
                assertTrue(command(g,status).detail().contains("simulated"));
                String restart=g.service().command("NODE-001","RESTART_SIMULATION");until(()->command(g,restart).status().equals("SUCCESS"));
                until(()->simulator.reconnects.sum()>=1);simulator.await();
                assertTrue(simulator.registrations.sum()>=7);assertTrue(simulator.failures.sum()>=3);
                assertTrue(g.service().alerts().stream().anyMatch(a->a.message().startsWith("High simulated CPU")));
                assertTrue(g.service().alerts().stream().anyMatch(a->a.message().startsWith("High simulated memory")));
                assertTrue(g.service().alerts().stream().anyMatch(a->a.message().contains("connectivity")));
                until(()->g.activeSessions()==0);assertEquals(0,g.statistics().snapshot().errors());
            }
        }
    }
}