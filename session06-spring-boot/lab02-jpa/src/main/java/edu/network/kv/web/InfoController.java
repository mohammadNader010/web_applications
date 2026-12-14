package edu.network.kv.web;

import edu.network.kv.config.KvProperties;
import edu.network.kv.service.KvService;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.LinkedHashMap;
import java.util.Map;

/** GET /info: which node answered, with which profile and store, on which thread. */
@RestController
public class InfoController {

    private final KvService service;
    private final KvProperties props;
    private final Environment env;

    public InfoController(KvService service, KvProperties props, Environment env) {
        this.service = service;
        this.props = props;
        this.env = env;
    }

    @GetMapping("/info")
    public Map<String, Object> info() {
        Map<String, Object> info = new LinkedHashMap<>();
        info.put("node", props.nodeName());
        info.put("profiles", Arrays.asList(env.getActiveProfiles()));
        info.put("store", service.storeName());
        info.put("database", env.getProperty("spring.datasource.url"));
        info.put("keys", service.size());
        info.put("thread", Thread.currentThread().getName());
        return info;
    }
}
