package com.jarvis.settings.dto;

import com.jarvis.settings.model.VoiceMode;
import jakarta.validation.constraints.Max;
import jakarta.validation.constraints.Min;
import jakarta.validation.constraints.NotBlank;
import jakarta.validation.constraints.NotNull;
import jakarta.validation.constraints.Pattern;
import jakarta.validation.constraints.Size;

/**
 * Request payload to update synchronized assistant preferences.
 */
public record UpdateSettingsRequest(
        @NotBlank(message = "assistantName is required")
        @Size(max = 50, message = "assistantName must not exceed 50 characters")
        String assistantName,

        @NotBlank(message = "preferredVoiceLang is required")
        @Pattern(regexp = "^(en-IN|hi-IN|mr-IN)$", message = "preferredVoiceLang must be en-IN, hi-IN, or mr-IN")
        String preferredVoiceLang,

        @NotNull(message = "voiceMode is required")
        VoiceMode voiceMode,

        boolean autoSpeak,

        @Min(value = 5, message = "standbyTimeoutSec must be at least 5")
        @Max(value = 60, message = "standbyTimeoutSec must not exceed 60")
        int standbyTimeoutSec,

        @Size(max = 100, message = "defaultLocation must not exceed 100 characters")
        String defaultLocation
) {}
