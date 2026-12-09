package com.jarvis.settings.service;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.settings.dto.SettingsResponse;
import com.jarvis.settings.dto.UpdateSettingsRequest;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages synchronized Jarvis preferences stored in {@code assistant_settings}.
 */
@Service
public class SettingsService {

    private final AssistantSettingsRepository settingsRepository;

    public SettingsService(AssistantSettingsRepository settingsRepository) {
        this.settingsRepository = settingsRepository;
    }

    @Transactional(readOnly = true)
    public SettingsResponse getSettings() {
        AssistantSettings settings = findDefaultRow();
        return SettingsResponse.from(settings);
    }

    @Transactional
    public SettingsResponse updateSettings(UpdateSettingsRequest request) {
        AssistantSettings settings = findDefaultRow();
        settings.setAssistantName(request.assistantName().trim());
        settings.setPreferredVoiceLang(request.preferredVoiceLang().trim());
        settings.setVoiceMode(request.voiceMode());
        settings.setAutoSpeak(request.autoSpeak());
        settings.setStandbyTimeoutSec(request.standbyTimeoutSec());
        String loc = request.defaultLocation() != null && !request.defaultLocation().isBlank()
                ? request.defaultLocation().trim()
                : null;
        settings.setDefaultLocation(loc);
        return SettingsResponse.from(settingsRepository.save(settings));
    }

    private AssistantSettings findDefaultRow() {
        return settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID)
                .orElseThrow(() -> new ResourceNotFoundException("Assistant settings not initialized"));
    }
}
