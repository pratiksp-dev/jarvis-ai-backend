package com.jarvis.auth.dto;

import java.time.Instant;

public record AuthStatusResponse(
        boolean securityEnabled,
        boolean passcodeConfigured,
        boolean authenticated,
        String sessionId,
        String deviceName,
        String csrfToken,
        Instant expiresAt,
        boolean locked,
        long retryAfterSeconds
) {
}
