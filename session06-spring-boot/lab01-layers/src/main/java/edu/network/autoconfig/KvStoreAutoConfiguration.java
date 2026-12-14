package edu.network.autoconfig;

import edu.network.kv.store.HashKvStore;
import edu.network.kv.store.KvStore;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * Our own auto-configuration, written exactly like Spring Boot writes its own.
 *
 * - It is OUTSIDE edu.network.kv, so component scanning never sees it.
 * - Spring Boot loads it because its name is listed in
 *   META-INF/spring/org.springframework.boot.autoconfigure.AutoConfiguration.imports
 * - Auto-configurations run AFTER our own beans are registered, so
 *   @ConditionalOnMissingBean can see whether we already defined a KvStore.
 *
 * Run with --debug and search the CONDITIONS EVALUATION REPORT for KvStoreAutoConfiguration.
 */
@AutoConfiguration
public class KvStoreAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean(KvStore.class)      // "only if the application has no KvStore"
    public KvStore defaultKvStore() {
        return new HashKvStore();
    }
}
