package edu.gateway;

public final class VirtualMain {
    public static void main(String[] args) throws Exception { Console.run(new BlockingGateway(Config.from(args),true),args); }
}