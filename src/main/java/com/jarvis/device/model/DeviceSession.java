package com.jarvis.device.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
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
 * Tracks issued JWT sessions per device for server-side revocation in cloud deployments.
 */
@Entity
@Table(name = "device_sessions")
public class DeviceSession {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "device_id", nullable = false)
    private Device device;

    @Column(name = "token_id", nullable = false, unique = true, length = 36)
    private String tokenId;

    @Column(name = "revoked", nullable = false)
    private boolean revoked;

    @Column(name = "revoked_at")
    private Instant revokedAt;

    @Column(name = "expires_at", nullable = false)
    private Instant expiresAt;

    @Column(name = "session_secret_hash", length = 128)
    private String sessionSecretHash;

    @Column(name = "csrf_token", length = 64)
    private String csrfToken;

    @Column(name = "last_used_at")
    private Instant lastUsedAt;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected DeviceSession() {}

    public DeviceSession(Device device, String tokenId, Instant expiresAt) {
        this(device, tokenId, null, null, expiresAt);
    }

    public DeviceSession(Device device, String tokenId, String sessionSecretHash, String csrfToken, Instant expiresAt) {
        this.device = device;
        this.tokenId = tokenId;
        this.sessionSecretHash = sessionSecretHash;
        this.csrfToken = csrfToken;
        this.expiresAt = expiresAt;
        this.revoked = false;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public void revoke() {
        this.revoked = true;
        this.revokedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public Device getDevice() {
        return device;
    }

    public String getTokenId() {
        return tokenId;
    }

    public boolean isRevoked() {
        return revoked;
    }

    public Instant getRevokedAt() {
        return revokedAt;
    }

    public Instant getExpiresAt() {
        return expiresAt;
    }

    public String getSessionSecretHash() {
        return sessionSecretHash;
    }

    public String getCsrfToken() {
        return csrfToken;
    }

    public Instant getLastUsedAt() {
        return lastUsedAt;
    }

    public void markUsed() {
        this.lastUsedAt = Instant.now();
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
