package com.jarvis.auth.dto;

import com.jarvis.device.model.DeviceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

public record AuthLoginRequest(
        @NotBlank(message = "Passcode is required.")
        @Size(min = 4, max = 128)
        String passcode,
        String deviceUid,
        String deviceName,
        DeviceType deviceType
) {
}
