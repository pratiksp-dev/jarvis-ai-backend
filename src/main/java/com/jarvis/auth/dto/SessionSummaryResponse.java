package com.jarvis.auth.dto;

import com.jarvis.device.model.DeviceType;
import java.time.Instant;

public record SessionSummaryResponse(
        String sessionId,
        String deviceUid,
        String deviceName,
        DeviceType deviceType,
        boolean current,
        boolean revoked,
        Instant expiresAt,
        Instant lastUsedAt,
        Instant createdAt
) {
}
