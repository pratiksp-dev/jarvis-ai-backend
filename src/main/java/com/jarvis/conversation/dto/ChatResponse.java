package com.jarvis.conversation.dto;

import com.jarvis.conversation.model.InputMode;
import java.time.Instant;

/**
 * Response payload returned after Jarvis processes a user turn.
 */
public record ChatResponse(
        Long conversationId,
        Long userMessageId,
        Long assistantMessageId,
        String reply,
        InputMode inputMode,
        Instant createdAt
) {}
