package edu.network.kv.store;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentHashMap;

/**
 * The store of Session 05, moved out of the controller.
 * NOT annotated with @Component: the bean is created by KvStoreAutoConfiguration,
 * and only when nobody else defined a KvStore (Step 4).
 * One instance is shared by all Tomcat worker threads: ConcurrentHashMap, as in Session 2.
 */
public class HashKvStore implements KvStore {

    private final ConcurrentHashMap<String, String> map = new ConcurrentHashMap<>();

    @Override
    public Optional<String> get(String key) {
        return Optional.ofNullable(map.get(key));
    }

    @Override
    public Map<String, String> findByPrefix(String prefix) {
        Map<String, String> result = new TreeMap<>();        // full scan, then sort
        map.forEach((k, v) -> {
            if (k.startsWith(prefix)) result.put(k, v);
        });
        return result;
    }

    @Override
    public boolean put(String key, String value) {
        return map.put(key, value) == null;
    }

    @Override
    public boolean delete(String key) {
        return map.remove(key) != null;
    }

    @Override
    public long size() {
        return map.size();
    }
}
