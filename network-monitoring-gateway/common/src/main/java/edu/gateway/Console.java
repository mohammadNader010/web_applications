package edu.gateway;

import java.io.*;
import java.util.concurrent.CountDownLatch;

public final class Console {
    private Console() { }
    public static String execute(Gateway g,String line) {
        String[] a=line.trim().split("\\s+");
        try {
            return switch(a[0]) {
                case "help" -> "help | devices [online|offline] | device ID | metrics ID | alerts | stats | commands | send ID GET_STATUS|RESTART_SIMULATION | quit";
                case "devices" -> {
                    if(a.length>2 || (a.length==2 && !a[1].equals("online") && !a[1].equals("offline"))) throw new IllegalArgumentException("devices [online|offline]");
                    yield g.service().devices().stream().filter(d->a.length==1 || (a[1].equals("online")?d.state()==DeviceService.State.ONLINE:d.state()!=DeviceService.State.ONLINE)).toList().toString();
                }
                case "device","metrics" -> { if(a.length!=2) throw new IllegalArgumentException("Device ID required");yield String.valueOf(g.service().device(a[1])); }
                case "alerts" -> g.service().alerts().toString();
                case "stats" -> g.statistics().snapshot().toString();
                case "commands" -> g.service().commands().toString();
                case "send" -> { if(a.length!=3) throw new IllegalArgumentException("send ID COMMAND");yield g.service().command(a[1],a[2]); }
                case "quit" -> { g.close();yield "Gateway stopped"; }
                default -> "Unknown command; type help";
            };
        } catch(IllegalArgumentException e) { return "ERROR " + e.getMessage(); }
    }
    public static void run(Gateway gateway,String[] args) throws Exception {
        CountDownLatch stopped=new CountDownLatch(1);
        Runtime.getRuntime().addShutdownHook(new Thread(()->{gateway.close();stopped.countDown();},"shutdown"));
        gateway.start();System.out.println("event=listening port="+gateway.port()+" java="+Runtime.version());
        if(Config.options(args).containsKey("no-console")) { stopped.await();return; }
        try(BufferedReader input=new BufferedReader(new InputStreamReader(System.in))) {
            String line;
            while((line=input.readLine())!=null) { System.out.println(execute(gateway,line));if(line.trim().equals("quit")) break; }
        } finally { gateway.close(); }
    }
}