package com.jarvis.conversation.dto;

import com.jarvis.conversation.model.Conversation;
import java.time.Instant;

/**
 * Summary representation of a synchronized conversation thread.
 */
public record ConversationSummaryResponse(
        Long id,
        String title,
        long messageCount,
        Instant createdAt,
        Instant updatedAt
) {
    public static ConversationSummaryResponse from(Conversation conversation, long messageCount) {
        return new ConversationSummaryResponse(
                conversation.getId(),
                conversation.getTitle(),
                messageCount,
                conversation.getCreatedAt(),
                conversation.getUpdatedAt()
        );
    }
}
