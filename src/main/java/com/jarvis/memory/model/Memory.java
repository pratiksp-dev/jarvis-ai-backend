package com.jarvis.memory.model;

import com.jarvis.conversation.model.Conversation;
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
import jakarta.persistence.PreUpdate;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Persistent long-term memory entry owned by a user and isolated by {@code ownerKey}.
 */
@Entity
@Table(name = "memories")
public class Memory {

    public static final String DEFAULT_OWNER_KEY = "local-owner";

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @Column(name = "owner_key", nullable = false, length = 64)
    private String ownerKey;

    @Enumerated(EnumType.STRING)
    @Column(name = "category", nullable = false, length = 32)
    private MemoryCategory category;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Enumerated(EnumType.STRING)
    @Column(name = "source_type", nullable = false, length = 32)
    private MemorySourceType sourceType;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "source_conversation_id")
    private Conversation sourceConversation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id")
    private Device device;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "updated_at", nullable = false)
    private Instant updatedAt;

    protected Memory() {}

    public Memory(
            String ownerKey,
            MemoryCategory category,
            String content,
            MemorySourceType sourceType,
            Conversation sourceConversation,
            Device device
    ) {
        this.ownerKey = (ownerKey == null || ownerKey.isBlank()) ? DEFAULT_OWNER_KEY : ownerKey.trim();
        this.category = category != null ? category : MemoryCategory.GENERAL;
        this.content = content;
        this.sourceType = sourceType != null ? sourceType : MemorySourceType.EXPLICIT_USER;
        this.sourceConversation = sourceConversation;
        this.device = device;
    }

    @PrePersist
    void onCreate() {
        Instant now = Instant.now();
        if (this.createdAt == null) {
            this.createdAt = now;
        }
        this.updatedAt = now;
    }

    @PreUpdate
    void onUpdate() {
        this.updatedAt = Instant.now();
    }

    public void updateDetails(MemoryCategory category, String content) {
        if (category != null) {
            this.category = category;
        }
        if (content != null && !content.isBlank()) {
            this.content = content.trim();
        }
        this.updatedAt = Instant.now();
    }

    public Long getId() {
        return id;
    }

    public String getOwnerKey() {
        return ownerKey;
    }

    public MemoryCategory getCategory() {
        return category;
    }

    public String getContent() {
        return content;
    }

    public MemorySourceType getSourceType() {
        return sourceType;
    }

    public Conversation getSourceConversation() {
        return sourceConversation;
    }

    public Device getDevice() {
        return device;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getUpdatedAt() {
        return updatedAt;
    }
}
