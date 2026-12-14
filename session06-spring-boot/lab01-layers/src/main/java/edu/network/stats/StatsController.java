package edu.network.stats;

import edu.network.kv.config.KvProperties;
import edu.network.kv.service.KvService;
import org.springframework.core.env.Environment;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Arrays;
import java.util.Map;

/**
 * Step 2: GET /stats answers 404. The class is correct. Why is it never called?
 * Look at the package of this class and the package of KvServerApplication.
 */
@RestController
public class StatsController {

    private final KvService service;
    private final KvProperties props;
    private final Environment env;

    public StatsController(KvService service, KvProperties props, Environment env) {
        this.service = service;
        this.props = props;
        this.env = env;
    }

    @GetMapping("/stats")
    public Map<String, Object> stats() {
        return Map.of(
                "node", props.nodeName(),
                "profiles", Arrays.asList(env.getActiveProfiles()),
                "store", service.storeName(),
                "keys", service.size());
    }
}
