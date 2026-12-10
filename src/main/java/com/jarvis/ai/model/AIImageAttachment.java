package com.jarvis.ai.model;

/**
 * Ephemeral in-memory image attachment passed to multimodal AI providers (never persisted to disk or DB).
 */
public record AIImageAttachment(
        String mimeType,
        String base64Data
) {}
