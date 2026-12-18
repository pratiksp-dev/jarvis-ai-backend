package com.jarvis.integration.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatCode;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.common.config.AppProperties;
import com.jarvis.integration.desktop.dto.CreatePairingRequest;
import com.jarvis.integration.desktop.dto.CreatePairingResponse;
import com.jarvis.integration.desktop.model.DesktopAgentErrorCode;
import com.jarvis.integration.desktop.service.AgentPairingService;
import com.jarvis.integration.desktop.service.CompositeWindowsAgentClient;
import com.jarvis.integration.desktop.service.DesktopAgentException;
import com.jarvis.integration.desktop.service.ProductionRelaySecurityGuard;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import jakarta.servlet.http.Cookie;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.http.MediaType;
import org.springframework.mock.env.MockEnvironment;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = {
        "app.security.enabled=true",
        "app.windows-agent.enabled=true",
        "app.windows-agent.relay-enabled=true",
        "app.windows-agent.local-loopback-enabled=false",
        "app.security.auth-rate-limit-per-min=100"
})
@AutoConfigureMockMvc
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class M5SecurityAndDeploymentReadinessTest {

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AssistantSettingsRepository settingsRepository;

    @Autowired
    private AgentPairingService pairingService;

    @Autowired
    private CompositeWindowsAgentClient windowsAgentClient;

    @BeforeEach
    void resetPasscodeState() {
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).orElseThrow();
        settings.setPasscodeHash(null);
        settings.setFailedPasscodeAttempts(0);
        settings.setPasscodeLockedUntil(null);
        settingsRepository.saveAndFlush(settings);
    }

    @Test
    void enforcesAuthHeadersProtectedRoutesCsrfAcrossMethodsAndRejectsUnsafeSchemes() throws Exception {
        // 1. All protected routes reject unauthenticated access and include defensive security headers
        for (String getRoute : List.of(
                "/api/v1/settings",
                "/api/v1/memories",
                "/api/v1/devices",
                "/api/v1/agent/status",
                "/api/v1/agent/pairings",
                "/api/v1/auth/sessions"
        )) {
            mockMvc.perform(get(getRoute))
                    .andExpect(status().isUnauthorized())
                    .andExpect(header().string("X-Content-Type-Options", "nosniff"))
                    .andExpect(header().string("X-Frame-Options", "DENY"))
                    .andExpect(header().string("Referrer-Policy", "no-referrer"));
        }

        mockMvc.perform(post("/api/v1/approvals/1/approve")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"deviceUid\":\"u1\"}"))
                .andExpect(status().isUnauthorized());

        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"message\":\"hello\"}"))
                .andExpect(status().isUnauthorized());

        // 2. Setup passcode & log in
        mockMvc.perform(post("/api/v1/auth/passcode/setup")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"newPasscode\":\"m5-security-pass\"}"))
                .andExpect(status().isOk());

        MvcResult loginRes = mockMvc.perform(post("/api/v1/auth/login")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"passcode\":\"m5-security-pass\",\"deviceUid\":\"win-m5\",\"deviceName\":\"M5 PC\"}"))
                .andExpect(status().isOk())
                .andReturn();

        Cookie sessionCookie = loginRes.getResponse().getCookie("TEJAS_SESSION");
        JsonNode loginJson = objectMapper.readTree(loginRes.getResponse().getContentAsString());
        String csrfToken = loginJson.get("csrfToken").asText();

        // 3. Missing or wrong CSRF token must be rejected on POST, PUT, DELETE
        mockMvc.perform(post("/api/v1/memories")
                        .cookie(sessionCookie)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"FACT\",\"content\":\"test\"}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(put("/api/v1/settings")
                        .cookie(sessionCookie)
                        .header("X-CSRF-Token", "wrong-csrf-token")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"assistantName\":\"Tejas\",\"preferredVoiceLang\":\"en-IN\",\"voiceMode\":\"CONTINUOUS\",\"autoSpeak\":true,\"standbyTimeoutSec\":25}"))
                .andExpect(status().isForbidden());

        mockMvc.perform(delete("/api/v1/memories/1")
                        .cookie(sessionCookie))
                .andExpect(status().isForbidden());

        // 4. Valid CSRF token succeeds
        mockMvc.perform(post("/api/v1/memories")
                        .cookie(sessionCookie)
                        .header("X-CSRF-Token", csrfToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"FACT\",\"content\":\"M5 verified\"}"))
                .andExpect(status().isCreated());

        // 5. Dangerous URL schemes rejected pre-dispatch
        ToolContext ctx = new ToolContext(1L, 1L, "win-m5", null, null, null, "local-owner");
        assertThatThrownBy(() -> windowsAgentClient.invoke(ctx, "browser_open_url", Map.of("url", "javascript:alert(1)")))
                .isInstanceOf(DesktopAgentException.class)
                .satisfies(ex -> assertThat(((DesktopAgentException) ex).getErrorCode())
                        .isEqualTo(DesktopAgentErrorCode.DESKTOP_ACTION_FAILED));

        assertThatThrownBy(() -> windowsAgentClient.invoke(ctx, "browser_open_url", Map.of("url", "file:///C:/Windows/System32/cmd.exe")))
                .isInstanceOf(DesktopAgentException.class)
                .satisfies(ex -> assertThat(((DesktopAgentException) ex).getErrorCode())
                        .isEqualTo(DesktopAgentErrorCode.DESKTOP_ACTION_FAILED));

        // 6. Revoked pairing rejects authentication immediately
        CreatePairingResponse pairing = pairingService.createPairing(new CreatePairingRequest("win-m5", "M5 PC"));
        assertThat(pairingService.authenticateConnection(pairing.pairingId(), pairing.pairingSecret(), "win-m5")).isPresent();
        pairingService.revokePairing(pairing.pairingId());
        assertThat(pairingService.authenticateConnection(pairing.pairingId(), pairing.pairingSecret(), "win-m5")).isEmpty();
    }

    @Test
    void productionRelaySecurityGuardBlocksUnauthenticatedRemoteRelayInProdProfile() {
        MockEnvironment prodEnv = new MockEnvironment();
        prodEnv.setActiveProfiles("prod");

        AppProperties unsafeProps = new AppProperties(
                null,
                new AppProperties.SecurityProperties(false),
                new AppProperties.CorsProperties(List.of("https://example.com"))
        );
        ProductionRelaySecurityGuard unsafeGuard = new ProductionRelaySecurityGuard(prodEnv, unsafeProps, true);
        assertThatThrownBy(() -> unsafeGuard.validate(true, false, true))
                .isInstanceOf(IllegalStateException.class)
                .hasMessageContaining("app.security.enabled=true");

        ProductionRelaySecurityGuard safeProdGuard = new ProductionRelaySecurityGuard(prodEnv,
                new AppProperties(null, new AppProperties.SecurityProperties(true), null), true);
        assertThatCode(() -> safeProdGuard.validate(true, true, true)).doesNotThrowAnyException();
        assertThatCode(() -> safeProdGuard.validate(true, false, false)).doesNotThrowAnyException();
    }
}
