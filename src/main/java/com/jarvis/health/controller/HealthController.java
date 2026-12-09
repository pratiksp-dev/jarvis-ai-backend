package com.jarvis.health.controller;

import com.jarvis.common.config.AppProperties;
import com.jarvis.health.dto.HealthResponse;
import java.time.Instant;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * Exposes system and database readiness checks.
 */
@RestController
@RequestMapping("/api/v1/health")
public class HealthController {

    private final JdbcTemplate jdbcTemplate;
    private final AppProperties appProperties;

    public HealthController(JdbcTemplate jdbcTemplate, AppProperties appProperties) {
        this.jdbcTemplate = jdbcTemplate;
        this.appProperties = appProperties;
    }

    @GetMapping
    public ResponseEntity<HealthResponse> checkHealth() {
        boolean dbUp = isDatabaseReachable();
        String provider = appProperties.ai() != null ? appProperties.ai().primaryProvider() : "unconfigured";
        boolean securityEnabled = appProperties.security() != null && appProperties.security().enabled();

        HealthResponse response = new HealthResponse(
                dbUp ? "UP" : "DEGRADED",
                dbUp ? "UP" : "DOWN",
                provider,
                securityEnabled,
                Instant.now()
        );
        return ResponseEntity.status(dbUp ? HttpStatus.OK : HttpStatus.SERVICE_UNAVAILABLE).body(response);
    }

    private boolean isDatabaseReachable() {
        try {
            Integer result = jdbcTemplate.queryForObject("SELECT 1", Integer.class);
            return result != null && result == 1;
        } catch (Exception ex) {
            return false;
        }
    }
}
