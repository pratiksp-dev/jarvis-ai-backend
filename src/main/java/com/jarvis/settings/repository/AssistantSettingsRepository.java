package com.jarvis.settings.repository;

import com.jarvis.settings.model.AssistantSettings;
import org.springframework.data.jpa.repository.JpaRepository;

/**
 * Persistence operations for synchronized assistant settings.
 */
public interface AssistantSettingsRepository extends JpaRepository<AssistantSettings, Long> {}
