package edu.network.kv.service;

import edu.network.kv.config.KvProperties;
import edu.network.kv.store.KvRecord;
import edu.network.kv.store.KvStore;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.List;
import java.util.Map;
import java.util.regex.Pattern;

/**
 * Business rules + transaction boundaries.
 *
 * @Transactional on the class: every public method runs in a transaction (readOnly for reads).
 * Methods that write override it with a read-write transaction.
 * Spring wraps this bean in a PROXY: the controller calls the proxy, the proxy opens the
 * transaction, calls the real method, then commits, or rolls back on a RuntimeException.
 */
@Service
@Transactional(readOnly = true)
public class KvService {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9:._-]+");

    private final KvStore store;
    private final KvProperties props;

    public KvService(KvStore store, KvProperties props) {
        this.store = store;
        this.props = props;
    }

    public KvRecord get(String key) {
        return store.get(key).orElseThrow(() -> new KeyNotFoundException(key));
    }

    public List<KvRecord> list(String prefix) {
        return store.findByPrefix(prefix == null ? "" : prefix);
    }

    /** @return true if created, false if replaced */
    @Transactional
    public boolean put(String key, String value) {
        check(key, value);
        return store.put(key, value.trim());
    }

    /**
     * All or nothing: one transaction for the whole batch.
     * The entries are checked one by one INSIDE the loop, so entry 3 can fail after
     * entries 1 and 2 were already written. The exception rolls everything back.
     */
    @Transactional
    public int putAll(Map<String, String> entries) {
        int count = 0;
        for (Map.Entry<String, String> e : entries.entrySet()) {
            check(e.getKey(), e.getValue());
            store.put(e.getKey(), e.getValue().trim());
            count++;
        }
        return count;
    }

    @Transactional
    public void delete(String key) {
        if (!store.delete(key)) {
            throw new KeyNotFoundException(key);
        }
    }

    public long size() {
        return store.size();
    }

    public String storeName() {
        return store.getClass().getSimpleName();
    }

    private void check(String key, String value) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("key '" + key + "' must match " + KEY.pattern());
        }
        if (key.length() > props.maxKeyLength()) {
            throw new IllegalArgumentException("key longer than " + props.maxKeyLength() + " characters");
        }
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("value of '" + key + "' must not be empty");
        }
        if (value.length() > props.maxValueLength()) {
            throw new IllegalArgumentException("value longer than " + props.maxValueLength() + " characters");
        }
    }
}
