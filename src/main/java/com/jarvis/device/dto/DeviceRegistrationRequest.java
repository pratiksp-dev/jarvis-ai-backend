package com.jarvis.device.dto;

import com.jarvis.device.model.DeviceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload to register or refresh presence for a client device.
 */
public record DeviceRegistrationRequest(
        @NotBlank(message = "deviceUid is required")
        @Pattern(
                regexp = "^[0-9a-fA-F]{8}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{4}-[0-9a-fA-F]{12}$",
                message = "deviceUid must be a valid UUID"
        )
        String deviceUid,

        @NotBlank(message = "deviceName is required")
        @Size(max = 100, message = "deviceName must not exceed 100 characters")
        String deviceName,

        @NotNull(message = "deviceType is required")
        DeviceType deviceType
) {}
