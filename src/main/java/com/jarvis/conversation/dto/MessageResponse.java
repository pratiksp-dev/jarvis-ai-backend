package com.jarvis.conversation.dto;

import com.jarvis.conversation.model.InputMode;
import com.jarvis.conversation.model.Message;
import com.jarvis.conversation.model.MessageRole;
import java.time.Instant;

/**
 * Client-facing message record (omits internal AI provider identifiers).
 */
public record MessageResponse(
        Long id,
        Long conversationId,
        MessageRole role,
        String content,
        String languageTag,
        InputMode inputMode,
        Instant createdAt
) {
    public static MessageResponse from(Message message) {
        return new MessageResponse(
                message.getId(),
                message.getConversation().getId(),
                message.getRole(),
                message.getContent(),
                message.getLanguageTag(),
                message.getInputMode(),
                message.getCreatedAt()
        );
    }
}
