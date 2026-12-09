package com.jarvis.common.config;

import java.util.List;
import org.springframework.boot.context.properties.ConfigurationProperties;

/**
 * Strongly-typed application configuration bound from {@code app.*} properties.
 */
@ConfigurationProperties(prefix = "app")
public record AppProperties(
        AiProperties ai,
        SecurityProperties security,
        CorsProperties cors
) {
    public record AiProperties(
            String primaryProvider,
            int contextWindowMessages,
            GeminiProperties gemini
    ) {
        public record GeminiProperties(
                String apiKey,
                String baseUrl,
                String model,
                int timeoutMs
        ) {}
    }

    public record SecurityProperties(boolean enabled) {}

    public record CorsProperties(List<String> allowedOrigins) {}
}
