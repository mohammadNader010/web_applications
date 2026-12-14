package edu.network.kv.store;

import edu.network.kv.entity.KvEntry;
import edu.network.kv.repository.KvEntryRepository;
import org.springframework.context.annotation.Profile;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Optional;

/**
 * The store for every profile EXCEPT "memory": rows in a database.
 * Must be called inside a transaction (KvService is @Transactional).
 */
@Component
@Profile("!memory")
public class JpaKvStore implements KvStore {

    private final KvEntryRepository repository;

    public JpaKvStore(KvEntryRepository repository) {
        this.repository = repository;
    }

    @Override
    public Optional<KvRecord> get(String key) {
        return repository.findById(key).map(KvEntry::toRecord);
    }

    @Override
    public List<KvRecord> findByPrefix(String prefix) {
        return repository.findByKeyStartingWithOrderByKeyAsc(prefix).stream()
                .map(KvEntry::toRecord)
                .toList();
    }

    @Override
    public boolean put(String key, String value) {
        Optional<KvEntry> existing = repository.findById(key);       // SELECT
        if (existing.isPresent()) {
            // No save() here. The entity is "managed": Hibernate compares it with the
            // copy it loaded and sends UPDATE at commit (dirty checking).
            existing.get().changeValue(value);
            return false;
        }
        // saveAndFlush: the INSERT is sent NOW (still inside the transaction, not committed).
        // Lab 02 Step 3 uses this to watch a rollback undo INSERTs that really reached the database.
        repository.saveAndFlush(new KvEntry(key, value));
        return true;
    }

    @Override
    public boolean delete(String key) {
        if (!repository.existsById(key)) {
            return false;
        }
        repository.deleteById(key);
        return true;
    }

    @Override
    public long size() {
        return repository.count();
    }
}
