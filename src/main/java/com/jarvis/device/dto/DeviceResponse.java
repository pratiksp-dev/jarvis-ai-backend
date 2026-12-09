package com.jarvis.device.dto;

import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceType;
import java.time.Instant;

/**
 * Public view of a registered client device.
 */
public record DeviceResponse(
        Long id,
        String deviceUid,
        String deviceName,
        DeviceType deviceType,
        Instant lastSeenAt,
        Instant createdAt
) {
    public static DeviceResponse from(Device device) {
        return new DeviceResponse(
                device.getId(),
                device.getDeviceUid(),
                device.getDeviceName(),
                device.getDeviceType(),
                device.getLastSeenAt(),
                device.getCreatedAt()
        );
    }
}
