package edu.network.kv.store;

import java.util.Map;
import java.util.Optional;

/**
 * Where the key-value pairs live. KvService only knows this interface,
 * so the storage can change without touching the service or the controller.
 */
public interface KvStore {

    Optional<String> get(String key);

    /** Entries whose key starts with prefix, sorted by key. */
    Map<String, String> findByPrefix(String prefix);

    /** @return true if the key was new, false if an old value was replaced */
    boolean put(String key, String value);

    boolean delete(String key);

    long size();
}
