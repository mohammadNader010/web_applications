package edu.gateway;

public final class NioMain {
    public static void main(String[] args) throws Exception { Console.run(new NioGateway(Config.from(args)),args); }
}