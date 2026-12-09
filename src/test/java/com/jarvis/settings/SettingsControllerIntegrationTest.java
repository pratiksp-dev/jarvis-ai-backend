package com.jarvis.settings;

import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest
@AutoConfigureMockMvc
@ActiveProfiles("test")
@Transactional
class SettingsControllerIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Test
    void readsAndUpdatesSyncedAssistantSettingsWithoutExposingPasscodeHash() throws Exception {
        mockMvc.perform(get("/api/v1/settings"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.assistantName").value("Jarvis"))
                .andExpect(jsonPath("$.preferredVoiceLang").value("en-IN"))
                .andExpect(jsonPath("$.voiceMode").value("CLICK_TO_TALK"))
                .andExpect(jsonPath("$.passcodeHash").doesNotExist());

        mockMvc.perform(put("/api/v1/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "assistantName": "Jarvis",
                                  "preferredVoiceLang": "hi-IN",
                                  "voiceMode": "CONTINUOUS",
                                  "autoSpeak": true,
                                  "standbyTimeoutSec": 15,
                                  "defaultLocation": "Pune"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.preferredVoiceLang").value("hi-IN"))
                .andExpect(jsonPath("$.voiceMode").value("CONTINUOUS"))
                .andExpect(jsonPath("$.standbyTimeoutSec").value(15))
                .andExpect(jsonPath("$.defaultLocation").value("Pune"));
    }

    @Test
    void rejectsInvalidSettingsBounds() throws Exception {
        mockMvc.perform(put("/api/v1/settings")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "assistantName": "Jarvis",
                                  "preferredVoiceLang": "fr-FR",
                                  "voiceMode": "CONTINUOUS",
                                  "autoSpeak": true,
                                  "standbyTimeoutSec": 2
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("preferredVoiceLang")))
                .andExpect(jsonPath("$.fieldErrors[*].field", hasItem("standbyTimeoutSec")));
    }
}
