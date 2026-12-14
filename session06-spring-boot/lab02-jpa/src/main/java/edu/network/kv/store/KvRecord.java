package edu.network.kv.store;

import java.time.Instant;

/** What a store returns: plain data, not a JPA entity. */
public record KvRecord(String key, String value, Instant updatedAt) {
}
