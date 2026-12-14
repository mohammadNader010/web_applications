package edu.network.kv;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * @SpringBootApplication = @Configuration + @EnableAutoConfiguration + @ComponentScan.
 * @ComponentScan starts HERE: package edu.network.kv and everything below it.
 * edu.network.stats is NOT below it (Step 2).
 *
 * @ConfigurationPropertiesScan finds records annotated with @ConfigurationProperties (KvProperties).
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class KvServerApplication {
    public static void main(String[] args) {
        SpringApplication.run(KvServerApplication.class, args);
    }
}
