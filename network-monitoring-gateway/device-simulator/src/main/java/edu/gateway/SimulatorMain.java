package edu.gateway;

public final class SimulatorMain {
    public static void main(String[] args) throws Exception {
        try(DeviceSimulator simulator=new DeviceSimulator(SimulatorConfig.from(args))) {
            Runtime.getRuntime().addShutdownHook(new Thread(simulator::close,"simulator-shutdown"));
            simulator.start();simulator.await();
            System.out.printf("registrations=%d reconnects=%d commands=%d connectionFailures=%d%n",simulator.registrations.sum(),simulator.reconnects.sum(),simulator.commands.sum(),simulator.failures.sum());
        }
    }
}