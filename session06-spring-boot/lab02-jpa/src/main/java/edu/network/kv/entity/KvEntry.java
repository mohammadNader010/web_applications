package edu.network.kv.entity;

import edu.network.kv.store.KvRecord;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.Id;
import jakarta.persistence.Table;

import java.time.Instant;

/**
 * One row of table kv_entry. Hibernate creates the table (ddl-auto=update) and writes the SQL.
 *
 *   kv_key     varchar(64)   primary key
 *   kv_value   varchar(1024) not null
 *   updated_at timestamp     not null
 *
 * "key" and "value" are reserved words in SQL, so the columns get other names.
 */
@Entity
@Table(name = "kv_entry")
public class KvEntry {

    @Id
    @Column(name = "kv_key", length = 64)
    private String key;

    @Column(name = "kv_value", nullable = false, length = 1024)
    private String value;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    /** JPA needs a no-argument constructor to build objects from rows. */
    protected KvEntry() {
    }

    public KvEntry(String key, String value) {
        this.key = key;
        this.value = value;
        this.updatedAt = Instant.now();
    }

    /** No setter for the key: the primary key never changes. */
    public void changeValue(String newValue) {
        this.value = newValue;
        this.updatedAt = Instant.now();
    }

    public String getKey() { return key; }
    public String getValue() { return value; }
    public Instant getUpdatedAt() { return updatedAt; }

    public KvRecord toRecord() {
        return new KvRecord(key, value, updatedAt);
    }
}
