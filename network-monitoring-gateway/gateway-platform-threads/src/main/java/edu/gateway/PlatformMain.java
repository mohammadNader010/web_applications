package edu.gateway;

public final class PlatformMain {
    public static void main(String[] args) throws Exception { Console.run(new BlockingGateway(Config.from(args),false),args); }
}