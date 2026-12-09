package com.jarvis.ai.model;

import com.jarvis.conversation.model.MessageRole;

/**
 * Represents a single prior turn passed to an {@link com.jarvis.ai.provider.AIProvider} for context.
 */
public record AIHistoryTurn(
        MessageRole role,
        String content
) {}
