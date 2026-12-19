package com.jarvis.integration.desktop.model;

import com.jarvis.device.model.Device;
import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Persistent pairing record associating a registered Windows device with a hashed agent credential.
 */
@Entity
@Table(name = "agent_pairings")
public class AgentPairing {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "pairing_id", nullable = false, unique = true, length = 64)
    private String pairingId;

    @ManyToOne(fetch = FetchType.EAGER, optional = false)
    @JoinColumn(name = "device_id", nullable = false)
    private Device device;

    @Column(name = "device_label", nullable = false, length = 100)
    private String deviceLabel;

    @Column(name = "owner_key", nullable = false, length = 64)
    private String ownerKey = "local-owner";

    @Column(name = "secret_hash", nullable = false, length = 128)
    private String secretHash;

    @Column(name = "capabilities_json", columnDefinition = "TEXT")
    private String capabilitiesJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private AgentPairingStatus status = AgentPairingStatus.PAIRED;

    @Column(name = "revoked", nullable = false)
    private boolean revoked = false;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "last_connected_at")
    private Instant lastConnectedAt;

    @Column(name = "last_heartbeat_at")
    private Instant lastHeartbeatAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected AgentPairing() {}

    public AgentPairing(String pairingId, Device device, String deviceLabel, String secretHash) {
        this(pairingId, device, deviceLabel, "local-owner", secretHash);
    }

    public AgentPairing(String pairingId, Device device, String deviceLabel, String ownerKey, String secretHash) {
        this.pairingId = pairingId;
        this.device = device;
        this.deviceLabel = deviceLabel;
        this.ownerKey = (ownerKey == null || ownerKey.isBlank()) ? "local-owner" : ownerKey.trim();
        this.secretHash = secretHash;
        this.status = AgentPairingStatus.PAIRED;
        this.revoked = false;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public void markOnline(String capabilitiesJson) {
        if (revoked) return;
        Instant now = Instant.now();
        this.status = AgentPairingStatus.ONLINE;
        this.capabilitiesJson = capabilitiesJson;
        this.lastConnectedAt = now;
        this.lastHeartbeatAt = now;
    }

    public void touchHeartbeat() {
        if (revoked) return;
        this.status = AgentPairingStatus.ONLINE;
        this.lastHeartbeatAt = Instant.now();
    }

    public void markOffline() {
        if (!revoked) {
            this.status = AgentPairingStatus.OFFLINE;
        }
    }

    public void revoke() {
        this.revoked = true;
        this.revokedAt = Instant.now();
        this.status = AgentPairingStatus.REVOKED;
    }

    public Long getId() { return id; }
    public String getPairingId() { return pairingId; }
    public Device getDevice() { return device; }
    public String getDeviceLabel() { return deviceLabel; }
    public String getOwnerKey() { return ownerKey; }
    public String getSecretHash() { return secretHash; }
    public String getCapabilitiesJson() { return capabilitiesJson; }
    public AgentPairingStatus getStatus() { return status; }
    public boolean isRevoked() { return revoked; }
    public Instant getRevokedAt() { return revokedAt; }
    public Instant getLastConnectedAt() { return lastConnectedAt; }
    public Instant getLastHeartbeatAt() { return lastHeartbeatAt; }
    public Instant getCreatedAt() { return createdAt; }
}
