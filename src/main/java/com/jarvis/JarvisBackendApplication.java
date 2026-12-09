package com.jarvis;

import org.springframework.boot.SpringApplication;
import org.springframework.boot.autoconfigure.SpringBootApplication;
import org.springframework.boot.context.properties.ConfigurationPropertiesScan;

/**
 * Entry point for the centralized Jarvis backend service.
 */
@SpringBootApplication
@ConfigurationPropertiesScan
public class JarvisBackendApplication {

    public static void main(String[] args) {
        SpringApplication.run(JarvisBackendApplication.class, args);
    }
}
