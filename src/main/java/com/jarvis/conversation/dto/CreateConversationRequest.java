package com.jarvis.conversation.dto;

import jakarta.validation.constraints.Size;

/**
 * Optional request payload to explicitly start a new conversation thread.
 */
public record CreateConversationRequest(
        @Size(max = 150, message = "title must not exceed 150 characters")
        String title,

        @Size(max = 36, message = "deviceUid must not exceed 36 characters")
        String deviceUid
) {}
