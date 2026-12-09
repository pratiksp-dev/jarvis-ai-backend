package com.jarvis.health.dto;

import java.time.Instant;

/**
 * Response payload for {@code GET /api/v1/health}.
 */
public record HealthResponse(
        String status,
        String database,
        String aiProvider,
        boolean securityEnabled,
        Instant timestamp
) {}
