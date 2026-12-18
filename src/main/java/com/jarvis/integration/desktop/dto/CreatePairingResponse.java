package com.jarvis.integration.desktop.dto;

import com.jarvis.integration.desktop.model.AgentPairingStatus;
import java.time.Instant;

/**
 * Returned ONCE when creating a new agent pairing. {@code pairingSecret} is never stored in plain text
 * and cannot be retrieved again after this response.
 */
public record CreatePairingResponse(
        String pairingId,
        String pairingSecret,
        String deviceUid,
        String deviceLabel,
        AgentPairingStatus status,
        Instant createdAt
) {
}
