package com.jarvis.integration.desktop.dto;

import com.jarvis.device.model.DeviceType;
import jakarta.validation.constraints.Size;

public record CreatePairingRequest(
        String deviceUid,
        @Size(max = 100) String deviceLabel,
        @Size(max = 64) String ownerKey,
        DeviceType deviceType
) {
    public CreatePairingRequest(String deviceUid, String deviceLabel) {
        this(deviceUid, deviceLabel, null, null);
    }

    public CreatePairingRequest(String deviceUid, String deviceLabel, String ownerKey) {
        this(deviceUid, deviceLabel, ownerKey, null);
    }
}
