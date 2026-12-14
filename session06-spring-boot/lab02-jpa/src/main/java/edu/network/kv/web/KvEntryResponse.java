package edu.network.kv.web;

import edu.network.kv.store.KvRecord;

import java.time.Instant;

/** The JSON we send back. A DTO: the entity never leaves the server. */
public record KvEntryResponse(String key, String value, Instant updatedAt) {
    public static KvEntryResponse from(KvRecord r) {
        return new KvEntryResponse(r.key(), r.value(), r.updatedAt());
    }
}
