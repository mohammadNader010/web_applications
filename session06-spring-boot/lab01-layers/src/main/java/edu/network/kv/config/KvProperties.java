package edu.network.kv.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/**
 * Every property that starts with "kv." lands here, typed.
 *   kv.node-name=dev-node        -> nodeName()
 *   kv.max-key-length=64         -> maxKeyLength()
 *   kv.max-value-length=256      -> maxValueLength()
 * Sources, strongest first: command line (--kv.node-name=x), environment (KV_NODE_NAME),
 * application-{profile}.properties, application.properties, @DefaultValue.
 */
@ConfigurationProperties(prefix = "kv")
public record KvProperties(
        @DefaultValue("node-1") String nodeName,
        @DefaultValue("64") int maxKeyLength,
        @DefaultValue("256") int maxValueLength) {
}
