package com.salarytracker.config;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.Arrays;

/**
 * Web 配置：访问口令拦截 + CORS
 */
@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final String[] allowedOriginPatterns;

    public WebConfig(@Value("${app.cors.allowed-origin-patterns:*}") String allowedOriginPatterns) {
        this.allowedOriginPatterns = Arrays.stream((allowedOriginPatterns == null ? "*" : allowedOriginPatterns).split(","))
                .map(String::trim)
                .filter(s -> !s.isEmpty())
                .toArray(String[]::new);
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        registry.addMapping("/api/**")
                .allowedOriginPatterns(allowedOriginPatterns.length == 0 ? new String[]{"*"} : allowedOriginPatterns)
                .allowedMethods("GET", "PUT", "POST", "PATCH", "DELETE", "OPTIONS")
                .allowedHeaders("Content-Type", "Authorization", "If-Match", "Idempotency-Key", "X-Trace-Id")
                .allowCredentials(true)
                .maxAge(3600);
    }
}
