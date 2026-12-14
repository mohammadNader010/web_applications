package edu.network.kv.store;

import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.concurrent.ConcurrentSkipListMap;

/**
 * The store for profile "memory" only: Lab 01's map. Lost at restart, not shared between
 * two server processes, and @Transactional cannot roll it back (Step 5).
 */
@Component
@Profile("memory")
public class InMemoryKvStore implements KvStore {

    private final ConcurrentSkipListMap<String, KvRecord> map = new ConcurrentSkipListMap<>();

    @Override
    public Optional<KvRecord> get(String key) {
        return Optional.ofNullable(map.get(key));
    }

    @Override
    public List<KvRecord> findByPrefix(String prefix) {
        return List.copyOf(map.subMap(prefix, prefix + Character.MAX_VALUE).values());
    }

    @Override
    public boolean put(String key, String value) {
        return map.put(key, new KvRecord(key, value, Instant.now())) == null;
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
