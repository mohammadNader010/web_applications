package edu.network.kv.web;

import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/** Adds our interceptor to Spring MVC. The interceptor bean is injected, not created with new. */
@Configuration
public class WebConfig implements WebMvcConfigurer {

    private final RequestLogInterceptor requestLog;

    public WebConfig(RequestLogInterceptor requestLog) {
        this.requestLog = requestLog;
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(requestLog).addPathPatterns("/**");
    }
}
