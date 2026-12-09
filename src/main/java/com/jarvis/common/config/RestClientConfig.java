package com.jarvis.common.config;

import java.time.Duration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.web.client.RestClient;

/**
 * Provides a {@link RestClient.Builder} backed by {@link SimpleClientHttpRequestFactory}
 * with explicit connect/read timeouts.
 */
@Configuration
public class RestClientConfig {

    @Bean
    RestClient.Builder restClientBuilder(AppProperties appProperties) {
        int timeoutMs = (appProperties.ai() != null
                && appProperties.ai().gemini() != null
                && appProperties.ai().gemini().timeoutMs() > 0)
                ? appProperties.ai().gemini().timeoutMs()
                : 20000;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofMillis(timeoutMs));
        factory.setReadTimeout(Duration.ofMillis(timeoutMs));

        return RestClient.builder().requestFactory(factory);
    }
}
