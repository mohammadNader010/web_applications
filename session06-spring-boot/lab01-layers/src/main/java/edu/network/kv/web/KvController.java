package edu.network.kv.web;

import edu.network.kv.service.KvService;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.*;

import java.util.ArrayList;
import java.util.List;

/**
 * Same endpoints as Session 05's KvController, but the controller only speaks HTTP:
 * read the request, call the service, choose the status. The Map moved to the store.
 */
@RestController
@RequestMapping("/kv")
public class KvController {

    private final KvService service;

    public KvController(KvService service) {          // constructor injection
        this.service = service;
    }

    // GET /kv?prefix=u
    @GetMapping
    public List<String> list(@RequestParam(defaultValue = "") String prefix) {
        List<String> result = new ArrayList<>();
        service.list(prefix).forEach((k, v) -> result.add(k + "=" + v));
        return result;
    }

    // GET /kv/{key}
    @GetMapping("/{key}")
    public ResponseEntity<String> get(@PathVariable String key) {
        return service.get(key)
                .map(ResponseEntity::ok)
                .orElse(ResponseEntity.notFound().build());
    }

    // POST /kv   body: city=damascus
    @PostMapping
    public ResponseEntity<String> create(@RequestBody String body) {
        int eq = body.indexOf('=');
        if (eq <= 0) {
            return ResponseEntity.badRequest().body("Expected format: key=value");
        }
        String key = body.substring(0, eq).trim();
        String value = body.substring(eq + 1).trim();
        boolean created = service.put(key, value);
        return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK)
                .body((created ? "Stored " : "Replaced ") + key + "=" + value);
    }

    // PUT /kv/{key}   body: aleppo
    @PutMapping("/{key}")
    public ResponseEntity<String> update(@PathVariable String key, @RequestBody String value) {
        boolean created = service.put(key, value);
        return ResponseEntity.status(created ? HttpStatus.CREATED : HttpStatus.OK)
                .body((created ? "Stored " : "Updated ") + key + "=" + value.trim());
    }

    // DELETE /kv/{key}
    @DeleteMapping("/{key}")
    public ResponseEntity<Void> delete(@PathVariable String key) {
        return service.delete(key)
                ? ResponseEntity.noContent().build()
                : ResponseEntity.notFound().build();
    }

    // A rule broken in the service (bad key, value too long) -> 400 instead of 500.
    // Lab 02 moves this to one @RestControllerAdvice for all controllers.
    @ExceptionHandler(IllegalArgumentException.class)
    public ResponseEntity<String> badRequest(IllegalArgumentException e) {
        return ResponseEntity.badRequest().body(e.getMessage());
    }
}
