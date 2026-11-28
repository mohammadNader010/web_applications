package edu.gateway;

import com.fasterxml.jackson.databind.JsonNode;
import java.io.*;
import java.lang.management.ManagementFactory;
import java.nio.file.*;
import java.time.*;
import java.util.*;
import java.util.concurrent.*;

/** Parent runs load; each measured Gateway gets an isolated, identically configured JVM. */
public final class BenchmarkMain {
    private BenchmarkMain() { }
    private static Gateway create(String mode) {
        Config c=new Config("127.0.0.1",0,10000,5000,5000);
        return switch(mode) {
            case "platform" -> new BlockingGateway(c,false);
            case "virtual" -> new BlockingGateway(c,true);
            case "nio" -> new NioGateway(c);
            default -> throw new IllegalArgumentException("Unknown mode");
        };
    }
    private static long cpu() { return ProcessHandle.current().info().totalCpuDuration().orElseThrow().toNanos(); }
    private static long rss() throws IOException {
        for(String line:Files.readAllLines(Path.of("/proc/self/status"))) if(line.startsWith("VmRSS:")) return Long.parseLong(line.split("\\s+")[1])*1024;
        return -1;
    }
    private static long heap() { return ManagementFactory.getMemoryMXBean().getHeapMemoryUsage().getUsed(); }
    private static double percentile(List<Long> values,double p) { return values.isEmpty()?Double.NaN:values.get(Math.max(0,(int)Math.ceil(p*values.size())-1))/1e6; }
    private static void worker(String mode,int warmup,int duration) throws Exception {
        try(Gateway g=create(mode)) {
            g.start();System.out.println("PORT "+g.port());System.out.flush();
            BufferedReader control=new BufferedReader(new InputStreamReader(System.in));
            if(!"START".equals(control.readLine())) return;
            long warmupEnd=System.nanoTime()+warmup*1_000_000_000L;
            drive(g,warmupEnd,null);g.service().drainAckLatencies();
            Statistics.Snapshot before=g.statistics().snapshot();long start=System.nanoTime(),cpuBefore=cpu();
            Samples samples=new Samples();drive(g,start+duration*1_000_000_000L,samples);
            double seconds=(System.nanoTime()-start)/1e9;double cpuPercent=(cpu()-cpuBefore)/1e9/seconds*100;
            Statistics.Snapshot after=g.statistics().snapshot();samples.latencies.addAll(g.service().drainAckLatencies());Collections.sort(samples.latencies);
            var n=Protocol.JSON.createObjectNode().put("mode",mode).put("seconds",seconds).put("successfulConnections",after.accepted()).put("activeConnections",after.active())
                .put("messagesPerSecond",(after.received()-before.received())/seconds).put("latencySamples",samples.latencies.size())
                .put("p50Ms",percentile(samples.latencies,.5)).put("p95Ms",percentile(samples.latencies,.95)).put("p99Ms",percentile(samples.latencies,.99))
                .put("cpuPercentOneCore",cpuPercent).put("peakSampledHeapMiB",samples.heap/1048576.0).put("peakSampledRssMiB",samples.rss/1048576.0)
                .put("peakPlatformThreads",samples.threads).put("peakApplicationPlatformThreads",samples.applicationThreads).put("virtualConnectionTasks",mode.equals("virtual")?after.active():0)
                .put("disconnections",after.disconnected()-before.disconnected()).put("protocolErrors",after.errors()-before.errors());
            System.out.println("RESULT "+n);System.out.flush();
            control.readLine(); // Keep sockets open until parent captures counters and stops load.
        }
    }
    private static final class Samples {
        long heap,rss;int threads,applicationThreads;final List<Long> latencies=new ArrayList<>();
        void sample(Gateway g) throws IOException {
            heap=Math.max(heap,heap());rss=Math.max(rss,rss());threads=Math.max(threads,ManagementFactory.getThreadMXBean().getThreadCount());
            int application=0;
            for(var info:ManagementFactory.getThreadMXBean().dumpAllThreads(false,false)) {
                String name=info.getThreadName();
                if(name.equals("main") || name.equals("acceptor") || name.equals("heartbeat-monitor") || name.equals("nio-event-loop") || name.startsWith("device-")) application++;
            }
            applicationThreads=Math.max(applicationThreads,application);latencies.addAll(g.service().drainAckLatencies());
        }
    }
    private static void drive(Gateway g,long deadline,Samples samples) throws Exception {
        long next=0;
        while(System.nanoTime()<deadline) {
            long now=System.nanoTime();
            if(now>=next) {
                for(DeviceService.DeviceInfo d:g.service().devices()) if(d.state()==DeviceService.State.ONLINE) {
                    try { g.service().command(d.id(),"GET_STATUS"); } catch(IllegalArgumentException e) { /* Outstanding command capacity is bounded. */ }
                }
                next=now+500_000_000;
            }
            if(samples!=null) samples.sample(g);else g.service().drainAckLatencies();
            Thread.sleep(25); // Management/measurement thread only, never the event loop.
        }
    }
    public static void main(String[] args) throws Exception {
        if(args.length>0 && args[0].equals("--worker")) { worker(args[1],Integer.parseInt(args[2]),Integer.parseInt(args[3]));return; }
        Map<String,String> o=Config.options(args);Config.checkOptions(o,"counts","warmup-seconds","seconds","output","modes");
        int warmup=Config.integer(o,"warmup-seconds",2),duration=Config.integer(o,"seconds",5);
        if(warmup<0 || duration<1) throw new IllegalArgumentException("Invalid duration");
        Path output=Path.of(o.getOrDefault("output","docs/benchmark-results.jsonl"));
        if(output.toAbsolutePath().getParent()!=null) Files.createDirectories(output.toAbsolutePath().getParent());
        try(BufferedWriter file=Files.newBufferedWriter(output)) {
            var environment=Protocol.JSON.createObjectNode().put("kind","environment").put("timestamp",Instant.now().toString())
                .put("java",System.getProperty("java.runtime.version")).put("os",System.getProperty("os.name")+" "+System.getProperty("os.version"))
                .put("processors",Runtime.getRuntime().availableProcessors()).put("warmupSeconds",warmup).put("measurementSeconds",duration)
                .put("jvmFlags","-Xms64m -Xmx256m -Xss512k -XX:ActiveProcessorCount=4").put("heartbeatMs",100).put("metricsMs",100).put("commandPeriodMs",500);
            file.write(environment.toString());file.newLine();file.flush();
            for(String countText:o.getOrDefault("counts","10,50,100,500").split(",")) {
                int count=Integer.parseInt(countText);if(count<1 || count>10000) throw new IllegalArgumentException("Invalid count");
                for(String mode:o.getOrDefault("modes","platform,virtual,nio").split(",")) {
                    if(!Set.of("platform","virtual","nio").contains(mode)) throw new IllegalArgumentException("Invalid mode");
                    List<String> command=List.of(Path.of(System.getProperty("java.home"),"bin","java").toString(),"-Xms64m","-Xmx256m","-Xss512k","-XX:ActiveProcessorCount=4","-cp",System.getProperty("java.class.path"),BenchmarkMain.class.getName(),"--worker",mode,""+warmup,""+duration);
                    Process process=new ProcessBuilder(command).redirectError(ProcessBuilder.Redirect.INHERIT).start();
                    Runtime.getRuntime().addShutdownHook(new Thread(process::destroy));
                    try {
                        BufferedReader reader=process.inputReader();String line;
                        int port=-1;
                        while((line=reader.readLine())!=null) { if(line.startsWith("PORT ")) { port=Integer.parseInt(line.substring(5));break; } }
                        if(port<0) throw new IOException("Worker did not start");
                        SimulatorConfig c=new SimulatorConfig("127.0.0.1",port,count,100,100,0,200,(warmup+duration+15)*1000L,42,0,85,85);
                        try(DeviceSimulator simulator=new DeviceSimulator(c)) {
                            simulator.start();long until=System.nanoTime()+10_000_000_000L;
                            while(simulator.registrations.sum()<count && System.nanoTime()<until && process.isAlive()) Thread.sleep(25);
                            process.outputWriter().write("START\n");process.outputWriter().flush();
                            String result=null;
                            while((line=reader.readLine())!=null) if(line.startsWith("RESULT ")) { result=line.substring(7);break; }
                            if(result==null) throw new IOException("Worker exited without results");
                            var n=(com.fasterxml.jackson.databind.node.ObjectNode)Protocol.JSON.readTree(result);
                            n.put("requestedDevices",count).put("failedConnections",simulator.failures.sum()).put("unconnectedDevices",Math.max(0,count-n.path("activeConnections").asInt()));
                            file.write(n.toString());file.newLine();file.flush();System.out.println(n);
                        }
                        process.outputWriter().write("STOP\n");process.outputWriter().flush();
                        if(!process.waitFor(10,TimeUnit.SECONDS)) throw new IOException("Worker shutdown timeout");
                        if(process.exitValue()!=0) throw new IOException("Worker exit "+process.exitValue());
                    } finally { if(process.isAlive()) { process.destroy();if(!process.waitFor(5,TimeUnit.SECONDS)) process.destroyForcibly(); } }
                }
            }
        }
    }
}
