package edu.network.kv.config;

import org.springframework.boot.context.properties.ConfigurationProperties;
import org.springframework.boot.context.properties.bind.DefaultValue;

/** kv.node-name, kv.max-key-length, kv.max-value-length (Lab 01). */
@ConfigurationProperties(prefix = "kv")
public record KvProperties(
        @DefaultValue("node-1") String nodeName,
        @DefaultValue("64") int maxKeyLength,
        @DefaultValue("1024") int maxValueLength) {
}
