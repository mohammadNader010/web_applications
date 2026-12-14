package edu.network.kv.config;

import edu.network.kv.service.KvService;
import org.springframework.beans.factory.config.ConfigurableListableBeanFactory;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.context.ConfigurableApplicationContext;
import org.springframework.core.env.Environment;
import org.springframework.stereotype.Component;

import java.util.Arrays;

/**
 * An ApplicationRunner runs once, when the container is ready (all beans created, Tomcat started).
 * It prints what the container built: profiles, properties, our beans and their scopes.
 */
@Component
public class StartupReport implements ApplicationRunner {

    private final ConfigurableApplicationContext context;
    private final KvService service;
    private final KvProperties props;
    private final Environment env;

    public StartupReport(ConfigurableApplicationContext context, KvService service,
                         KvProperties props, Environment env) {
        this.context = context;
        this.service = service;
        this.props = props;
        this.env = env;
    }

    @Override
    public void run(ApplicationArguments args) {
        ConfigurableListableBeanFactory factory = context.getBeanFactory();
        System.out.println();
        System.out.println("=============== STARTUP REPORT ===============");
        System.out.println("active profiles : " + Arrays.toString(env.getActiveProfiles())
                + "   default: " + Arrays.toString(env.getDefaultProfiles()));
        System.out.println("server.port     : " + env.getProperty("server.port"));
        System.out.println("kv.*            : " + props);
        System.out.println("KvStore bean    : " + service.storeName());
        System.out.println("our beans (name -> class, scope):");
        for (String name : factory.getBeanDefinitionNames()) {
            Class<?> type = factory.getType(name);
            if (type != null && type.getName().startsWith("edu.network")) {
                String scope = factory.getBeanDefinition(name).getScope();
                System.out.printf("   %-26s %-45s %s%n", name, type.getName(),
                        scope.isEmpty() ? "singleton" : scope);
            }
        }
        // Singleton: the KvService injected here and the one the controller got are the SAME object.
        KvService fromContainer = context.getBean(KvService.class);
        System.out.println("same KvService object everywhere? " + (fromContainer == service)
                + "  (identity " + Integer.toHexString(System.identityHashCode(service)) + ")");
        System.out.println("==============================================");
        System.out.println();
    }
}
