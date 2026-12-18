package com.jarvis.auth;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import jakarta.servlet.http.Cookie;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "app.security.enabled=true",
        "app.security.max-failed-passcodes=5",
        "app.security.auth-rate-limit-per-min=100"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class M1AuthAndCsrfIntegrationTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AssistantSettingsRepository settingsRepository;

    @BeforeEach
    void resetPasscodeState() {
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).orElseThrow();
        settings.setPasscodeHash(null);
        settings.setFailedPasscodeAttempts(0);
        settings.setPasscodeLockedUntil(null);
        settingsRepository.saveAndFlush(settings);
    }

    @Test
    void enforcesAuthenticationCsrfLockoutSessionRevocationAndPairingIsolation() throws Exception {
        // 1. Public endpoints remain reachable; protected endpoints return 401
        mockMvc.perform(get("/api/v1/health"))
                .andExpect(status().isOk());

        mockMvc.perform(get("/api/v1/auth/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.securityEnabled").value(true))
                .andExpect(jsonPath("$.passcodeConfigured").value(false))
                .andExpect(jsonPath("$.authenticated").value(false));

        mockMvc.perform(get("/api/v1/agent/pairings"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\"}"))
                .andExpect(status().isUnauthorized());

        // 2. Initial passcode setup works once; subsequent unauthenticated setup fails with 403
        mockMvc.perform(post("/api/v1/auth/passcode/setup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPasscode\":\"tejas-secret-99\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.passcodeConfigured").value(true));

        mockMvc.perform(post("/api/v1/auth/passcode/setup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPasscode\":\"attacker-override\"}"))
                .andExpect(status().isForbidden());

        // 3. Repeated failed passcodes trigger 429 lockout
        for (int i = 0; i < 5; i++) {
            mockMvc.perform(post("/api/v1/auth/login")
                            .contentType(MediaType.APPLICATION_JSON)
                            .content("{\"passcode\":\"wrong-pass\"}"))
                    .andExpect(status().isUnauthorized());
        }
        mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passcode\":\"tejas-secret-99\"}"))
                .andExpect(status().isTooManyRequests())
                .andExpect(header().exists(HttpHeaders.RETRY_AFTER));

        // Clear lockout for login verification
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).orElseThrow();
        settings.setFailedPasscodeAttempts(0);
        settings.setPasscodeLockedUntil(null);
        settingsRepository.saveAndFlush(settings);

        // 4. Valid login sets HttpOnly cookie and returns CSRF token without exposing cookie secret in JSON
        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "passcode": "tejas-secret-99",
                                  "deviceUid": "win-op-1",
                                  "deviceName": "Workstation"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.authenticated").value(true))
                .andExpect(jsonPath("$.csrfToken").isNotEmpty())
                .andReturn();

        Cookie sessionCookie = loginRes.getResponse().getCookie("TEJAS_SESSION");
        assertThat(sessionCookie).isNotNull();
        assertThat(sessionCookie.isHttpOnly()).isTrue();
        assertThat(loginRes.getResponse().getContentAsString()).doesNotContain(sessionCookie.getValue());

        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String csrfToken = loginJson.get("csrfToken").asText();
        String sessionId = loginJson.get("sessionId").asText();

        // 5. Cookie-authenticated GET works; POST/PUT without valid X-CSRF-Token returns 403
        mockMvc.perform(get("/api/v1/agent/pairings").cookie(sessionCookie))
                .andExpect(status().isOk());

        mockMvc.perform(put("/api/v1/settings")
                        .cookie(sessionCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "assistantName": "Tejas",
                                  "preferredVoiceLang": "en-IN",
                                  "voiceMode": "CONTINUOUS",
                                  "autoSpeak": true,
                                  "standbyTimeoutSec": 25
                                }
                                """))
                .andExpect(status().isForbidden());

        // 6. Pairing creation succeeds with cookie + CSRF; list never leaks pairingSecret
        MvcResult pairingRes = mockMvc.perform(post("/api/v1/agent/pairings")
                        .cookie(sessionCookie)
                        .header("X-CSRF-Token", csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceUid\":\"win-op-1\",\"deviceLabel\":\"Pratik Laptop\"}"))
                .andExpect(status().isCreated())
                .andExpect(jsonPath("$.pairingId").isNotEmpty())
                .andExpect(jsonPath("$.pairingSecret").isNotEmpty())
                .andReturn();

        JsonNode pairingJson = objectMapper.readTree(pairingRes.getResponse().getContentAsString());
        String rawPairingSecret = pairingJson.get("pairingSecret").asText();

        String listBody = mockMvc.perform(get("/api/v1/agent/pairings").cookie(sessionCookie))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[0].deviceLabel").value("Pratik Laptop"))
                .andReturn()
                .getResponse()
                .getContentAsString();
        assertThat(listBody).doesNotContain(rawPairingSecret);
        assertThat(listBody).doesNotContain("secretHash");

        // 7. Revoking session invalidates subsequent cookie usage immediately
        mockMvc.perform(post("/api/v1/auth/sessions/{id}/revoke", sessionId)
                        .cookie(sessionCookie)
                        .header("X-CSRF-Token", csrfToken))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.revoked").value(true));

        mockMvc.perform(get("/api/v1/agent/pairings").cookie(sessionCookie))
                .andExpect(status().isUnauthorized());
    }
}
