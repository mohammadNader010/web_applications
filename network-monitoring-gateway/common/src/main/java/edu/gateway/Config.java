package edu.gateway;

import java.util.*;

public record Config(String host, int port, long heartbeatMs, long commandMs, long ioMs, int sendBufferBytes) {
    public Config(String host,int port,long heartbeatMs,long commandMs,long ioMs) { this(host,port,heartbeatMs,commandMs,ioMs,0); }
    public Config {
        if (host == null || host.isBlank() || port < 0 || port > 65535 || heartbeatMs < 50 || commandMs < 50 || ioMs < 100 || sendBufferBytes < 0)
            throw new IllegalArgumentException("Invalid gateway configuration");
    }
    public static Config from(String[] args) {
        Map<String,String> o = options(args);
        checkOptions(o, "host", "port", "heartbeat-timeout-ms", "command-timeout-ms", "io-timeout-ms", "no-console", "send-buffer-bytes");
        return new Config(o.getOrDefault("host", "127.0.0.1"), integer(o,"port",7100),
            number(o,"heartbeat-timeout-ms",5000), number(o,"command-timeout-ms",3000), number(o,"io-timeout-ms",5000), integer(o,"send-buffer-bytes",0));
    }
    public static Map<String,String> options(String[] args) {
        Map<String,String> map = new HashMap<>();
        for (int i=0;i<args.length;i++) {
            if (!args[i].startsWith("--")) throw new IllegalArgumentException("Expected --option");
            String key=args[i].substring(2);
            String value = key.equals("no-console") ? "true" : (++i<args.length ? args[i] : null);
            if (value==null || map.putIfAbsent(key,value)!=null) throw new IllegalArgumentException("Missing/duplicate option " + key);
        }
        return map;
    }
    public static void checkOptions(Map<String,String> o, String... keys) {
        Set<String> allowed = Set.of(keys);
        for (String k:o.keySet()) if (!allowed.contains(k)) throw new IllegalArgumentException("Unknown option: " + k);
    }
    public static int integer(Map<String,String> o,String k,int d) { return Integer.parseInt(o.getOrDefault(k,""+d)); }
    public static long number(Map<String,String> o,String k,long d) { return Long.parseLong(o.getOrDefault(k,""+d)); }
}