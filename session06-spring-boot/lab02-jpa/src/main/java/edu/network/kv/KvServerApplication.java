package edu.network.kv;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

@SpringBootApplication
@ConfigurationPropertiesScan
public class KvServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(KvServerApplication.class, args);
    }
}
