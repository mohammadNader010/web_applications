package edu.network.kv.store;

import java.util.Map;
import java.util.Optional;
import java.util.TreeMap;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * Keys kept sorted (ConcurrentSkipListMap, thread-safe): a prefix search is a range scan,
 * not a full scan. Redis does not do this; a database index does.
 *
 * Step 4: remove the // in front of @Component and restart.
 * The default HashKvStore from KvStoreAutoConfiguration then backs off.
 */
// @org.springframework.stereotype.Component
public class SortedKvStore implements KvStore {

    private final ConcurrentSkipListMap<String, String> map = new ConcurrentSkipListMap<>();

    @Override
    public Optional<String> get(String key) {
        return Optional.ofNullable(map.get(key));
    }

    @Override
    public Map<String, String> findByPrefix(String prefix) {
        // every key k with  prefix <= k < prefix + '￿'
        return new TreeMap<>(map.subMap(prefix, prefix + Character.MAX_VALUE));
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
