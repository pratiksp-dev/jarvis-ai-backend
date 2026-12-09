package com.jarvis.device.service;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.device.dto.DeviceResponse;
import com.jarvis.device.model.Device;
import com.jarvis.device.repository.DeviceRepository;
import java.util.List;
import java.util.Locale;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Handles idempotent device registration and presence tracking.
 */
@Service
public class DeviceService {

    private final DeviceRepository deviceRepository;

    public DeviceService(DeviceRepository deviceRepository) {
        this.deviceRepository = deviceRepository;
    }

    /**
     * Registers a new device or updates metadata and {@code lastSeenAt} for an existing UID.
     */
    @Transactional
    public DeviceResponse registerOrUpdate(DeviceRegistrationRequest request) {
        String normalizedUid = normalizeUid(request.deviceUid());
        String trimmedName = request.deviceName().trim();

        Device device = deviceRepository.findByDeviceUid(normalizedUid)
                .map(existing -> {
                    existing.updatePresence(trimmedName, request.deviceType());
                    return existing;
                })
                .orElseGet(() -> new Device(normalizedUid, trimmedName, request.deviceType()));

        Device saved = deviceRepository.save(device);
        return DeviceResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<DeviceResponse> listDevices() {
        return deviceRepository.findAllByOrderByLastSeenAtDesc().stream()
                .map(DeviceResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public DeviceResponse getByUid(String deviceUid) {
        String normalizedUid = normalizeUid(deviceUid);
        Device device = deviceRepository.findByDeviceUid(normalizedUid)
                .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + normalizedUid));
        return DeviceResponse.from(device);
    }

    private String normalizeUid(String deviceUid) {
        return deviceUid.trim().toLowerCase(Locale.ROOT);
    }
}
