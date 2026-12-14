package edu.network.kv.service;

import edu.network.kv.config.KvProperties;
import edu.network.kv.store.KvStore;
import org.springframework.stereotype.Service;

import java.util.Map;
import java.util.Optional;
import java.util.regex.Pattern;

/**
 * The rules of our key-value service. No HTTP here (no ResponseEntity, no status codes)
 * and no storage details (no Map): both arrive through the constructor.
 */
@Service
public class KvService {

    private static final Pattern KEY = Pattern.compile("[A-Za-z0-9:._-]+");

    private final KvStore store;
    private final KvProperties props;

    // Constructor injection: Spring passes the KvStore bean and the KvProperties bean.
    // One constructor -> no @Autowired needed. final fields -> never null, never changed.
    public KvService(KvStore store, KvProperties props) {
        this.store = store;
        this.props = props;
    }

    public Optional<String> get(String key) {
        return store.get(key);
    }

    public Map<String, String> list(String prefix) {
        return store.findByPrefix(prefix == null ? "" : prefix);
    }

    /** @return true if created, false if replaced */
    public boolean put(String key, String value) {
        checkKey(key);
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException("value must not be empty");
        }
        if (value.length() > props.maxValueLength()) {
            throw new IllegalArgumentException("value longer than " + props.maxValueLength() + " characters");
        }
        return store.put(key, value.trim());
    }

    public boolean delete(String key) {
        return store.delete(key);
    }

    public long size() {
        return store.size();
    }

    public String storeName() {
        return store.getClass().getSimpleName();
    }

    private void checkKey(String key) {
        if (key == null || !KEY.matcher(key).matches()) {
            throw new IllegalArgumentException("key must match " + KEY.pattern());
        }
        if (key.length() > props.maxKeyLength()) {
            throw new IllegalArgumentException("key longer than " + props.maxKeyLength() + " characters");
        }
    }
}
