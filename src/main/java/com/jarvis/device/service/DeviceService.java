package com.jarvis.device.service;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.device.dto.DeviceResponse;
import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.integration.desktop.model.AgentPairing;
import com.jarvis.integration.desktop.repository.AgentPairingRepository;
import com.jarvis.integration.desktop.service.AgentRelayRegistry;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.beans.factory.annotation.Autowired;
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
    private final AgentPairingRepository pairingRepository;
    private final AgentRelayRegistry relayRegistry;
    private final TransactionTemplate transactionTemplate;

    public DeviceService(DeviceRepository deviceRepository, TransactionTemplate transactionTemplate) {
        this(deviceRepository, null, null, transactionTemplate);
    }

    @Autowired
    public DeviceService(
            DeviceRepository deviceRepository,
            AgentPairingRepository pairingRepository,
            AgentRelayRegistry relayRegistry,
            TransactionTemplate transactionTemplate
    ) {
        this.deviceRepository = deviceRepository;
        this.pairingRepository = pairingRepository;
        this.relayRegistry = relayRegistry;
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

    public void deleteDevice(String deviceUid) {
        String normalizedUid = normalizeUid(deviceUid);
        transactionTemplate.executeWithoutResult(status -> {
            Device device = deviceRepository.findByDeviceUid(normalizedUid)
                    .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + normalizedUid));
            boolean hasOnlinePairing = pairingRepository != null && relayRegistry != null
                    && pairingRepository.findByDeviceDeviceUidOrderByCreatedAtDesc(normalizedUid).stream()
                            .anyMatch(p -> !p.isRevoked() && relayRegistry.isOnline(p.getPairingId()));
            if (hasOnlinePairing) {
                throw new IllegalStateException("Cannot delete a device with an active online desktop companion pairing.");
            }
            deviceRepository.delete(device);
        });
    }

    public int cleanupStaleDevices(String excludeUid) {
        String normalizedExclude = excludeUid != null && !excludeUid.isBlank() ? normalizeUid(excludeUid) : null;
        Integer count = transactionTemplate.execute(status -> {
            Set<String> protectedUids = pairingRepository != null
                    ? pairingRepository.findAllByOrderByCreatedAtDesc().stream()
                            .filter(p -> !p.isRevoked() && p.getDevice() != null && p.getDevice().getDeviceUid() != null)
                            .map(p -> normalizeUid(p.getDevice().getDeviceUid()))
                            .collect(Collectors.toSet())
                    : Set.of();
            int deleted = 0;
            for (Device device : deviceRepository.findAllByOrderByLastSeenAtDesc()) {
                String uid = normalizeUid(device.getDeviceUid());
                if ((normalizedExclude == null || !normalizedExclude.equals(uid)) && !protectedUids.contains(uid)) {
                    deviceRepository.delete(device);
                    deleted++;
                }
            }
            return deleted;
        });
        return count != null ? count : 0;
    }

    private String normalizeUid(String deviceUid) {
        return deviceUid.trim().toLowerCase(Locale.ROOT);
    }
}
