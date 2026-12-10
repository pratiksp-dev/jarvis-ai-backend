package com.jarvis.memory.dto;

import com.jarvis.memory.model.Memory;
import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.model.MemorySourceType;
import java.time.Instant;

/**
 * API representation of a stored long-term memory.
 */
public record MemoryResponse(
        Long id,
        String ownerKey,
        MemoryCategory category,
        String content,
        MemorySourceType sourceType,
        Long sourceConversationId,
        Instant createdAt,
        Instant updatedAt
) {
    public static MemoryResponse from(Memory m) {
        return new MemoryResponse(
                m.getId(),
                m.getOwnerKey(),
                m.getCategory(),
                m.getContent(),
                m.getSourceType(),
                m.getSourceConversation() != null ? m.getSourceConversation().getId() : null,
                m.getCreatedAt(),
                m.getUpdatedAt()
        );
    }
}
