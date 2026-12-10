package com.jarvis.memory.dto;

import com.jarvis.memory.model.MemoryCategory;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload to update an existing memory entry.
 */
public record UpdateMemoryRequest(
        @Size(max = 64) String ownerKey,
        MemoryCategory category,
        @NotBlank(message = "content is required")
        @Size(max = 2000, message = "content must not exceed 2000 characters")
        String content
) {}
