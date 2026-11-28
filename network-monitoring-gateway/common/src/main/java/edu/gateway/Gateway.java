package edu.gateway;

import java.io.IOException;

public interface Gateway extends AutoCloseable {
    void start() throws IOException;
    int port();
    DeviceService service();
    Statistics statistics();
    int activeSessions();
    void close();
}