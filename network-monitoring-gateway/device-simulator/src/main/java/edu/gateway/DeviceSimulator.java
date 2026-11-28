package edu.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.*;
import java.net.*;
import java.nio.ByteBuffer;
import java.time.Instant;
import java.util.*;
import java.util.concurrent.*;
import java.util.concurrent.atomic.LongAdder;

/** Values are simulated; each independent device owns exactly one virtual-thread task. */
public final class DeviceSimulator implements AutoCloseable {
    private final SimulatorConfig config;
    private final ExecutorService workers=Executors.newVirtualThreadPerTaskExecutor();
    private final Set<Socket> sockets=ConcurrentHashMap.newKeySet();
    private final List<Future<?>> futures=new ArrayList<>();
    private volatile boolean running;
    public final LongAdder registrations=new LongAdder(), reconnects=new LongAdder(), commands=new LongAdder(), failures=new LongAdder();
    public DeviceSimulator(SimulatorConfig config) { this.config=config; }
    public void start() {
        if(running || workers.isShutdown()) throw new IllegalStateException("Simulator cannot be restarted");
        running=true;
        long deadline=System.nanoTime()+config.durationMs()*1_000_000;
        for(int i=1;i<=config.devices();i++) { final int index=i;futures.add(workers.submit(()->device(index,deadline))); }
    }
    public void await() throws InterruptedException,ExecutionException { for(Future<?> f:futures) f.get(); }
    private void device(int index,long deadline) {
        String id="NODE-%03d".formatted(index);
        Random random=new Random(config.seed()+index);
        boolean seen=false,faultInjected=false;
        long received=0,sent=0;
        while(running && System.nanoTime()<deadline) {
            try(Socket socket=new Socket()) {
                sockets.add(socket);
                try {
                    socket.connect(new InetSocketAddress(config.host(),config.port()),2000);socket.setTcpNoDelay(true);socket.setSoTimeout(2000);
                    InputStream in=socket.getInputStream();OutputStream out=socket.getOutputStream();
                    Protocol.write(out,Protocol.message("REGISTER",id).put("deviceName","Simulated device "+index));
                    JsonNode reply=Protocol.read(in);
                    if(reply==null || !reply.path("type").asText().equals("REGISTER_ACK")) throw new IOException("Registration rejected: "+reply);
                    registrations.increment();if(seen) reconnects.increment();seen=true;
                    Protocol.write(out,Protocol.message("ALERT",id).put("severity","INFO").put("message","Simulated connectivity established"));
                    socket.setSoTimeout(20);
                    Protocol.Decoder decoder=new Protocol.Decoder();byte[] bytes=new byte[8192];
                    long connected=System.nanoTime(), heartbeat=0,metric=0;
                    double cpu=0,memory=0;boolean restart=false;
                    while(running && System.nanoTime()<deadline && !restart) {
                        long now=System.nanoTime();
                        if(now>=heartbeat) {
                            Protocol.write(out,Protocol.message("HEARTBEAT",id).put("timestamp",Instant.now().getEpochSecond()));
                            heartbeat=now+config.heartbeatMs()*1_000_000;
                        }
                        if(now>=metric) {
                            cpu=Math.min(100,Math.max(0,50+random.nextGaussian()*22));memory=Math.min(100,Math.max(0,65+random.nextGaussian()*15));
                            received+=random.nextInt(100000);sent+=random.nextInt(50000);
                            Protocol.write(out,Protocol.message("METRIC",id).put("cpuUsage",cpu).put("memoryUsage",memory).put("bytesReceived",received).put("bytesSent",sent));
                            if(cpu>=config.cpuThreshold()) alert(out,id,"High simulated CPU: "+cpu);
                            if(memory>=config.memoryThreshold()) alert(out,id,"High simulated memory: "+memory);
                            metric=now+config.metricsMs()*1_000_000;
                            if(random.nextDouble()<config.faultProbability()) throw new IOException("Injected probabilistic connection loss");
                        }
                        if(!faultInjected && config.faultAfterMs()>0 && now-connected>=config.faultAfterMs()*1_000_000) {
                            faultInjected=true;throw new IOException("Injected deterministic connection loss");
                        }
                        List<byte[]> frames=new ArrayList<>();
                        try {
                            int n=in.read(bytes);if(n==-1) throw new EOFException("Gateway closed");
                            decoder.accept(ByteBuffer.wrap(bytes,0,n),frames::add);
                        } catch(SocketTimeoutException e) { continue; }
                        for(byte[] body:frames) {
                            JsonNode message=Protocol.parse(body);
                            if(message.path("type").asText().equals("ERROR")) throw new IOException("Gateway error: "+message);
                            if(!message.path("type").asText().equals("COMMAND") || !message.path("deviceId").asText().equals(id)) throw new IOException("Unexpected gateway message");
                            String operation=message.path("command").asText();
                            boolean supported=Set.of("GET_STATUS","RESTART_SIMULATION").contains(operation);
                            commands.increment();
                            Protocol.write(out,Protocol.message("ACK",id).put("commandId",message.path("commandId").asText())
                                .put("status",supported?"SUCCESS":"FAILED").put("detail",operation.equals("RESTART_SIMULATION")?"Simulated restart; reconnect after backoff":"ONLINE simulated cpu="+cpu+" memory="+memory+" bytesReceived="+received+" bytesSent="+sent));
                            if(operation.equals("RESTART_SIMULATION")) { restart=true;received=0;sent=0;break; }
                        }
                    }
                    Protocol.write(out,Protocol.message("DISCONNECT",id));
                    // Wait briefly for the server to consume DISCONNECT before reusing the ID.
                    socket.setSoTimeout(1000);while(in.read(bytes)!=-1) { }
                } finally { sockets.remove(socket); }
            } catch(IOException e) { failures.increment();if(running) System.err.println("event=device_reconnect device="+id+" detail="+e.getMessage()); }
            if(running && System.nanoTime()<deadline) {
                try { Thread.sleep(config.reconnectMs()); } catch(InterruptedException e) { Thread.currentThread().interrupt();return; }
            }
        }
    }
    private static void alert(OutputStream out,String id,String detail) throws IOException {
        Protocol.write(out,Protocol.message("ALERT",id).put("severity","WARNING").put("message",detail));
    }
    public void close() {
        running=false;
        // Normal duration sends DISCONNECT; external shutdown closes sockets to unblock handlers.
        for(Socket s:sockets) try { s.close(); } catch(IOException ignored) { }
        workers.shutdownNow();
        try { workers.awaitTermination(5,TimeUnit.SECONDS); } catch(InterruptedException e) { Thread.currentThread().interrupt(); }
    }
}