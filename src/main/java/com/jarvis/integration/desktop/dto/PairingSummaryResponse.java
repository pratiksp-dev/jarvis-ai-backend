package com.jarvis.integration.desktop.dto;

import com.jarvis.integration.desktop.model.AgentPairingStatus;
import java.time.Instant;
import java.util.List;

public record PairingSummaryResponse(
        String pairingId,
        String deviceUid,
        String deviceLabel,
        AgentPairingStatus status,
        boolean online,
        boolean revoked,
        List<String> capabilities,
        Instant lastConnectedAt,
        Instant lastHeartbeatAt,
        Instant createdAt
) {
}
