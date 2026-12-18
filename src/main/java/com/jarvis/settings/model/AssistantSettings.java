package com.jarvis.settings.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.Id;
import jakarta.persistence.PrePersist;
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Single-row assistant configuration synchronized across all client devices.
 */
@Entity
@Table(name = "assistant_settings")
public class AssistantSettings {

    public static final long DEFAULT_ROW_ID = 1L;

    @Id
    private Long id = DEFAULT_ROW_ID;

    @Column(name = "assistant_name", nullable = false, length = 50)
    private String assistantName;

    @Column(name = "preferred_voice_lang", nullable = false, length = 16)
    private String preferredVoiceLang;

    @Enumerated(EnumType.STRING)
    @Column(name = "voice_mode", nullable = false, length = 24)
    private VoiceMode voiceMode;

    @Column(name = "auto_speak", nullable = false)
    private boolean autoSpeak;

    @Column(name = "standby_timeout_sec", nullable = false)
    private int standbyTimeoutSec;

    @Column(name = "default_location", length = 100)
    private String defaultLocation;

    @Column(name = "passcode_hash", length = 100)
    private String passcodeHash;

    @Column(name = "failed_passcode_attempts", nullable = false)
    private int failedPasscodeAttempts = 0;

    @Column(name = "passcode_locked_until")
    private Instant passcodeLockedUntil;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected AssistantSettings() {}

    @PrePersist
    @PreUpdate
    void touch() {
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getAssistantName() {
        return assistantName;
    }

    public void setAssistantName(String assistantName) {
        this.assistantName = assistantName;
    }

    public String getPreferredVoiceLang() {
        return preferredVoiceLang;
    }

    public void setPreferredVoiceLang(String preferredVoiceLang) {
        this.preferredVoiceLang = preferredVoiceLang;
    }

    public VoiceMode getVoiceMode() {
        return voiceMode;
    }

    public void setVoiceMode(VoiceMode voiceMode) {
        this.voiceMode = voiceMode;
    }

    public boolean isAutoSpeak() {
        return autoSpeak;
    }

    public void setAutoSpeak(boolean autoSpeak) {
        this.autoSpeak = autoSpeak;
    }

    public int getStandbyTimeoutSec() {
        return standbyTimeoutSec;
    }

    public void setStandbyTimeoutSec(int standbyTimeoutSec) {
        this.standbyTimeoutSec = standbyTimeoutSec;
    }

    public String getDefaultLocation() {
        return defaultLocation;
    }

    public void setDefaultLocation(String defaultLocation) {
        this.defaultLocation = defaultLocation;
    }

    public String getPasscodeHash() {
        return passcodeHash;
    }

    public void setPasscodeHash(String passcodeHash) {
        this.passcodeHash = passcodeHash;
    }

    public int getFailedPasscodeAttempts() {
        return failedPasscodeAttempts;
    }

    public void setFailedPasscodeAttempts(int failedPasscodeAttempts) {
        this.failedPasscodeAttempts = failedPasscodeAttempts;
    }

    public Instant getPasscodeLockedUntil() {
        return passcodeLockedUntil;
    }

    public void setPasscodeLockedUntil(Instant passcodeLockedUntil) {
        this.passcodeLockedUntil = passcodeLockedUntil;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
