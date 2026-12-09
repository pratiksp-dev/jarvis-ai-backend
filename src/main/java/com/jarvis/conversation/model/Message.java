package com.jarvis.conversation.model;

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
 * Individual message inside a {@link Conversation}, attributed to a source device.
 */
@Entity
@Table(name = "messages")
public class Message {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "conversation_id", nullable = false)
    private Conversation conversation;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "device_id")
    private Device device;

    @Enumerated(EnumType.STRING)
    @Column(name = "role", nullable = false, length = 16)
    private MessageRole role;

    @Column(name = "content", nullable = false, columnDefinition = "TEXT")
    private String content;

    @Column(name = "language_tag", length = 16)
    private String languageTag;

    @Enumerated(EnumType.STRING)
    @Column(name = "input_mode", nullable = false, length = 16)
    private InputMode inputMode = InputMode.TEXT;

    @Column(name = "ai_provider", length = 32)
    private String aiProvider;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected Message() {}

    public Message(
            Conversation conversation,
            Device device,
            MessageRole role,
            String content,
            String languageTag,
            InputMode inputMode,
            String aiProvider
    ) {
        this.conversation = conversation;
        this.device = device;
        this.role = role;
        this.content = content;
        this.languageTag = languageTag;
        this.inputMode = inputMode != null ? inputMode : InputMode.TEXT;
        this.aiProvider = aiProvider;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public Conversation getConversation() {
        return conversation;
    }

    public Device getDevice() {
        return device;
    }

    public MessageRole getRole() {
        return role;
    }

    public String getContent() {
        return content;
    }

    public String getLanguageTag() {
        return languageTag;
    }

    public InputMode getInputMode() {
        return inputMode;
    }

    public String getAiProvider() {
        return aiProvider;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
