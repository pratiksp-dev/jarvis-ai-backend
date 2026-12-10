package com.jarvis.memory.dto;

import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.model.MemorySourceType;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload to create an explicit persistent memory entry.
 */
public record CreateMemoryRequest(
        @Size(max = 64) String ownerKey,
        MemoryCategory category,
        @NotBlank(message = "content is required")
        @Size(max = 2000, message = "content must not exceed 2000 characters")
        String content,
        MemorySourceType sourceType,
        Long conversationId,
        @Size(max = 36) String deviceUid
) {}
