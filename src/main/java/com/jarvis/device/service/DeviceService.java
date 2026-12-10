package com.jarvis.device.service;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.device.dto.DeviceResponse;
import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import java.util.List;
import java.util.Locale;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Handles idempotent, concurrency-safe device registration and presence tracking.
 */
@Service
public class DeviceService {

    private final DeviceRepository deviceRepository;
    private final TransactionTemplate transactionTemplate;

    public DeviceService(DeviceRepository deviceRepository, TransactionTemplate transactionTemplate) {
        this.deviceRepository = deviceRepository;
        this.transactionTemplate = transactionTemplate;
    }

    /**
     * Registers a new device or updates metadata and {@code lastSeenAt} for an existing UID.
     * Retries once cleanly if a concurrent request inserted the same {@code deviceUid} first.
     */
    public DeviceResponse registerOrUpdate(DeviceRegistrationRequest request) {
        String normalizedUid = normalizeUid(request.deviceUid());
        String trimmedName = request.deviceName().trim();
        try {
            return transactionTemplate.execute(status -> upsertDevice(normalizedUid, trimmedName, request.deviceType()));
        } catch (DataIntegrityViolationException concurrentInsert) {
            return transactionTemplate.execute(status -> upsertDevice(normalizedUid, trimmedName, request.deviceType()));
        }
    }

    private DeviceResponse upsertDevice(String normalizedUid, String trimmedName, DeviceType deviceType) {
        Device device = deviceRepository.findByDeviceUid(normalizedUid)
                .map(existing -> {
                    existing.updatePresence(trimmedName, deviceType);
                    return existing;
                })
                .orElseGet(() -> new Device(normalizedUid, trimmedName, deviceType));

        Device saved = deviceRepository.saveAndFlush(device);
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
