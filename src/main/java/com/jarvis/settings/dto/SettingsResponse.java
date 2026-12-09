package com.jarvis.settings.dto;

import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.model.VoiceMode;
import java.time.Instant;

/**
 * Public view of synchronized assistant settings (excludes passcode hash).
 */
public record SettingsResponse(
        String assistantName,
        String preferredVoiceLang,
        VoiceMode voiceMode,
        boolean autoSpeak,
        int standbyTimeoutSec,
        String defaultLocation,
        Instant updatedAt
) {
    public static SettingsResponse from(AssistantSettings settings) {
        return new SettingsResponse(
                settings.getAssistantName(),
                settings.getPreferredVoiceLang(),
                settings.getVoiceMode(),
                settings.isAutoSpeak(),
                settings.getStandbyTimeoutSec(),
                settings.getDefaultLocation(),
                settings.getUpdatedAt()
        );
    }
}
