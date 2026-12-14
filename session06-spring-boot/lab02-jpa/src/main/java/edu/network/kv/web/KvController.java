package edu.network.kv.web;

import edu.network.kv.service.KvService;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * A REST resource: /kv/{key}. JSON in, JSON out. Stateless: every request carries
 * everything the server needs, nothing is remembered between requests in this JVM.
 *
 *   GET    /kv?prefix=c   200  list
 *   GET    /kv/{key}      200  or 404
 *   PUT    /kv/{key}      201 (created) or 200 (replaced). Idempotent: send it twice, same result.
 *   POST   /kv/batch      201  all entries, or none (one transaction)
 *   DELETE /kv/{key}      204  or 404
 *
 * No try/catch: errors become exceptions, ApiErrorHandler turns them into status codes.
 */
@RestController
@RequestMapping("/kv")
public class KvController {

    private final KvService service;

    public KvController(KvService service) {
        this.service = service;
    }

    @GetMapping
    public List<KvEntryResponse> list(@RequestParam(defaultValue = "") String prefix) {
        return service.list(prefix).stream().map(KvEntryResponse::from).toList();
    }

    @GetMapping("/{key}")
    public KvEntryResponse get(@PathVariable String key) {
        return KvEntryResponse.from(service.get(key));
    }

    @PutMapping("/{key}")
    public ResponseEntity<KvEntryResponse> put(@PathVariable String key,
                                               @Valid @RequestBody PutValueRequest body) {
        boolean created = service.put(key, body.value());
        KvEntryResponse saved = KvEntryResponse.from(service.get(key));
        return created
                ? ResponseEntity.created(URI.create("/kv/" + key)).body(saved)
                : ResponseEntity.ok(saved);
    }

    @PostMapping("/batch")
    public ResponseEntity<Map<String, Integer>> batch(@Valid @RequestBody BatchRequest body) {
        Map<String, String> entries = new LinkedHashMap<>();         // keeps the request order
        body.entries().forEach(e -> entries.put(e.key(), e.value()));
        int stored = service.putAll(entries);
        return ResponseEntity.status(201).body(Map.of("stored", stored));
    }

    @DeleteMapping("/{key}")
    public ResponseEntity<Void> delete(@PathVariable String key) {
        service.delete(key);
        return ResponseEntity.noContent().build();
    }
}
