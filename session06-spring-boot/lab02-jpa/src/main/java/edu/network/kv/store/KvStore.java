package edu.network.kv.store;

import java.util.List;
import java.util.Optional;

/** Same idea as Lab 01: the service only knows this interface. */
public interface KvStore {

    Optional<KvRecord> get(String key);

    List<KvRecord> findByPrefix(String prefix);

    /** @return true if the key was new, false if an old value was replaced */
    boolean put(String key, String value);

    boolean delete(String key);

    long size();
}
