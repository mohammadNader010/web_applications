package edu.gateway;

import java.util.Map;

public record SimulatorConfig(String host,int port,int devices,long heartbeatMs,long metricsMs,
    double faultProbability,long reconnectMs,long durationMs,long seed,long faultAfterMs,double cpuThreshold,double memoryThreshold) {
    public SimulatorConfig {
        if(host.isBlank() || port<1 || port>65535 || devices<1 || devices>10000 || heartbeatMs<10 || metricsMs<10 || reconnectMs<10 || durationMs<1 || faultAfterMs<0 || !Double.isFinite(faultProbability) || faultProbability<0 || faultProbability>1 || !Double.isFinite(cpuThreshold) || !Double.isFinite(memoryThreshold) || cpuThreshold<0 || cpuThreshold>100 || memoryThreshold<0 || memoryThreshold>100)
            throw new IllegalArgumentException("Invalid simulator configuration");
    }
    public static SimulatorConfig from(String[] args) {
        Map<String,String> o=Config.options(args);
        Config.checkOptions(o,"host","port","devices","heartbeat-ms","metrics-ms","fault-probability","reconnect-ms","duration-ms","seed","fault-after-ms","cpu-threshold","memory-threshold");
        return new SimulatorConfig(o.getOrDefault("host","127.0.0.1"),Config.integer(o,"port",7100),Config.integer(o,"devices",10),
            Config.number(o,"heartbeat-ms",1000),Config.number(o,"metrics-ms",1000),Double.parseDouble(o.getOrDefault("fault-probability","0")),
            Config.number(o,"reconnect-ms",500),Config.number(o,"duration-ms",60000),Config.number(o,"seed",42),Config.number(o,"fault-after-ms",0),
            Double.parseDouble(o.getOrDefault("cpu-threshold","85")),Double.parseDouble(o.getOrDefault("memory-threshold","85")));
    }
}