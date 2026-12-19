package com.jarvis.integration.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.auth.service.CryptoTokenUtil;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.device.service.DeviceService;
import com.jarvis.integration.desktop.dto.CreatePairingRequest;
import com.jarvis.integration.desktop.dto.CreatePairingResponse;
import com.jarvis.integration.desktop.dto.PairingSummaryResponse;
import com.jarvis.integration.desktop.model.AgentPairing;
import com.jarvis.integration.desktop.repository.AgentPairingRepository;
import java.util.List;
import java.util.Locale;
import java.util.Optional;
import java.util.UUID;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Manages Windows companion pairing credentials (storing only SHA-256 secret hashes),
 * WebSocket handshake verification, presence updates, and immediate revocation.
 */
@Service
public class AgentPairingService {

    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private final AgentPairingRepository pairingRepository;
    private final DeviceRepository deviceRepository;
    private final DeviceService deviceService;
    private final AgentRelayRegistry relayRegistry;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public AgentPairingService(
            AgentPairingRepository pairingRepository,
            DeviceRepository deviceRepository,
            DeviceService deviceService,
            AgentRelayRegistry relayRegistry,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper
    ) {
        this.pairingRepository = pairingRepository;
        this.deviceRepository = deviceRepository;
        this.deviceService = deviceService;
        this.relayRegistry = relayRegistry;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    public CreatePairingResponse createPairing(CreatePairingRequest request) {
        String rawUid = (request != null && request.deviceUid() != null && !request.deviceUid().isBlank())
                ? request.deviceUid().trim().toLowerCase(Locale.ROOT)
                : UUID.randomUUID().toString();
        String normalizedUid = rawUid.length() > 36 ? rawUid.substring(0, 36) : rawUid;
        DeviceType deviceType = (request != null && request.deviceType() != null)
                ? request.deviceType()
                : DeviceType.WINDOWS_PWA;
        String defaultLabel = (deviceType == DeviceType.ANDROID_MOBILE_COMPANION
                || deviceType == DeviceType.ANDROID_MOBILE_PWA
                || deviceType == DeviceType.ANDROID_TABLET_PWA)
                ? "Android Mobile Companion"
                : "Windows Workstation";
        String label = (request != null && request.deviceLabel() != null && !request.deviceLabel().isBlank())
                ? request.deviceLabel().trim()
                : defaultLabel;
        String ownerKey = (request != null && request.ownerKey() != null && !request.ownerKey().isBlank())
                ? request.ownerKey().trim()
                : "local-owner";

        deviceService.registerOrUpdate(new DeviceRegistrationRequest(normalizedUid, label, deviceType));

        String pairingId = "pair_" + UUID.randomUUID();
        String rawSecret = "tjs_" + CryptoTokenUtil.generateOpaqueToken(32);
        String secretHash = CryptoTokenUtil.sha256Hex(rawSecret);

        AgentPairing saved = transactionTemplate.execute(status -> {
            Device device = deviceRepository.findByDeviceUid(normalizedUid)
                    .orElseThrow(() -> new ResourceNotFoundException("Device not found: " + normalizedUid));
            AgentPairing pairing = new AgentPairing(pairingId, device, label, ownerKey, secretHash);
            return pairingRepository.save(pairing);
        });

        return new CreatePairingResponse(
                saved.getPairingId(),
                normalizedUid.isBlank() ? null : rawSecret,
                normalizedUid,
                saved.getDeviceLabel(),
                saved.getStatus(),
                saved.getCreatedAt()
        );
    }

    public Optional<AuthenticatedAgent> authenticateConnection(
            String pairingId,
            String rawSecret,
            String expectedDeviceUid
    ) {
        if (pairingId == null || pairingId.isBlank() || rawSecret == null || rawSecret.isBlank()) {
            return Optional.empty();
        }
        String presentedHash = CryptoTokenUtil.sha256Hex(rawSecret.trim());
        return transactionTemplate.execute(status -> {
            Optional<AgentPairing> opt = pairingRepository.findByPairingId(pairingId.trim());
            if (opt.isEmpty()) {
                return Optional.empty();
            }
            AgentPairing pairing = opt.get();
            if (pairing.isRevoked()) {
                return Optional.empty();
            }
            if (!CryptoTokenUtil.constantTimeEquals(presentedHash, pairing.getSecretHash())) {
                return Optional.empty();
            }
            String boundUid = pairing.getDevice() != null ? pairing.getDevice().getDeviceUid() : "";
            if (expectedDeviceUid != null && !expectedDeviceUid.isBlank()
                    && !boundUid.equalsIgnoreCase(expectedDeviceUid.trim())) {
                return Optional.empty();
            }
            return Optional.of(new AuthenticatedAgent(pairing.getPairingId(), boundUid, pairing.getDeviceLabel()));
        });
    }

    public void markOnline(String pairingId, List<String> acceptedCapabilities) {
        String capsJson;
        try {
            capsJson = objectMapper.writeValueAsString(acceptedCapabilities != null ? acceptedCapabilities : List.of());
        } catch (Exception ex) {
            capsJson = "[]";
        }
        String finalCapsJson = capsJson;
        transactionTemplate.executeWithoutResult(status ->
                pairingRepository.findByPairingId(pairingId).ifPresent(pairing -> {
                    pairing.markOnline(finalCapsJson);
                    pairingRepository.save(pairing);
                })
        );
    }

    public void markHeartbeat(String pairingId) {
        transactionTemplate.executeWithoutResult(status ->
                pairingRepository.findByPairingId(pairingId).ifPresent(pairing -> {
                    pairing.touchHeartbeat();
                    pairingRepository.save(pairing);
                })
        );
    }

    public void markOffline(String pairingId) {
        if (pairingId == null || pairingId.isBlank()) return;
        transactionTemplate.executeWithoutResult(status ->
                pairingRepository.findByPairingId(pairingId).ifPresent(pairing -> {
                    pairing.markOffline();
                    pairingRepository.save(pairing);
                })
        );
    }

    public List<PairingSummaryResponse> listPairings() {
        return transactionTemplate.execute(status ->
                pairingRepository.findAllByOrderByCreatedAtDesc().stream()
                        .map(this::toSummary)
                        .toList()
        );
    }

    public PairingSummaryResponse revokePairing(String pairingId) {
        if (pairingId == null || pairingId.isBlank()) {
            throw new ResourceNotFoundException("Pairing not found.");
        }
        PairingSummaryResponse summary = transactionTemplate.execute(status -> {
            AgentPairing pairing = pairingRepository.findByPairingId(pairingId.trim())
                    .orElseThrow(() -> new ResourceNotFoundException("Agent pairing not found: " + pairingId));
            pairing.revoke();
            AgentPairing saved = pairingRepository.save(pairing);
            return toSummary(saved);
        });
        relayRegistry.closeSession(pairingId.trim(), "Pairing revoked by operator.");
        return summary;
    }

    private PairingSummaryResponse toSummary(AgentPairing pairing) {
        boolean online = !pairing.isRevoked() && relayRegistry.isOnline(pairing.getPairingId());
        return new PairingSummaryResponse(
                pairing.getPairingId(),
                pairing.getDevice() != null ? pairing.getDevice().getDeviceUid() : null,
                pairing.getDeviceLabel(),
                pairing.getStatus(),
                online,
                pairing.isRevoked(),
                parseCapabilities(pairing.getCapabilitiesJson()),
                pairing.getLastConnectedAt(),
                pairing.getLastHeartbeatAt(),
                pairing.getCreatedAt()
        );
    }

    private List<String> parseCapabilities(String json) {
        if (json == null || json.isBlank()) {
            return List.of();
        }
        try {
            return objectMapper.readValue(json, STRING_LIST_TYPE);
        } catch (Exception ex) {
            return List.of();
        }
    }

    public record AuthenticatedAgent(String pairingId, String deviceUid, String deviceLabel) {
    }
}
