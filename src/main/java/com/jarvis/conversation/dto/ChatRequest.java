package com.jarvis.conversation.dto;

import com.jarvis.conversation.model.InputMode;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.Size;

/**
 * Request payload for submitting a text or voice utterance to Jarvis,
 * enriched with automatic system location and local time telemetry.
 */
public record ChatRequest(
        Long conversationId,

        @Size(max = 36, message = "deviceUid must not exceed 36 characters")
        String deviceUid,

        @NotBlank(message = "message is required")
        @Size(max = 8000, message = "message must not exceed 8000 characters")
        String message,

        InputMode inputMode,

        @Size(max = 16, message = "languageTag must not exceed 16 characters")
        String languageTag,

        Double latitude,

        Double longitude,

        @Size(max = 64, message = "timeZone must not exceed 64 characters")
        String timeZone,

        @Size(max = 64, message = "localTime must not exceed 64 characters")
        String localTime
) {}
