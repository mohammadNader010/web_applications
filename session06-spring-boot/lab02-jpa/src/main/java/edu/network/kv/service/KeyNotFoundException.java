package edu.network.kv.service;

/** Thrown by the service; ApiErrorHandler turns it into 404. */
public class KeyNotFoundException extends RuntimeException {
    public KeyNotFoundException(String key) {
        super("key '" + key + "' does not exist");
    }
}
