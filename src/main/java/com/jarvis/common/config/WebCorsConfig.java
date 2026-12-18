package com.jarvis.common.config;

import java.util.List;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.servlet.config.annotation.CorsRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

/**
 * Configures CORS origins for the React PWA clients.
 */
@Configuration
public class WebCorsConfig implements WebMvcConfigurer {

    private final AppProperties appProperties;

    public WebCorsConfig(AppProperties appProperties) {
        this.appProperties = appProperties;
    }

    @Override
    public void addCorsMappings(CorsRegistry registry) {
        List<String> origins = appProperties.cors() != null && appProperties.cors().allowedOrigins() != null
                ? appProperties.cors().allowedOrigins().stream()
                        .map(String::trim)
                        .filter(origin -> !origin.isEmpty())
                        .toList()
                : List.of();
        boolean wildcardOrigin = origins.stream().anyMatch("*"::equals);
        registry.addMapping("/api/**")
                .allowedOrigins(origins.toArray(String[]::new))
                .allowedMethods("GET", "POST", "PUT", "DELETE", "OPTIONS")
                .allowedHeaders("Content-Type", "Authorization", "X-Device-Uid", "X-CSRF-Token")
                .allowCredentials(!origins.isEmpty() && !wildcardOrigin)
                .maxAge(3600);
    }
}
