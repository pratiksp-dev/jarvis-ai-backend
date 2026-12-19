package com.jarvis.integration.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.device.repository.DeviceSessionRepository;
import com.jarvis.integration.desktop.repository.AgentPairingRepository;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.client.TestRestTemplate;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.http.HttpEntity;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.test.annotation.DirtiesContext;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.security.enabled=true",
                "app.windows-agent.enabled=true",
                "app.windows-agent.relay-enabled=true",
                "app.windows-agent.local-loopback-enabled=false",
                "app.windows-agent.timeout-ms=3000",
                "app.security.auth-rate-limit-per-min=100"
        }
)
@ActiveProfiles("test")
@DirtiesContext(classMode = DirtiesContext.ClassMode.BEFORE_EACH_TEST_METHOD)
class MultiSessionDesktopOnlineAndCleanupIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private TestRestTemplate restTemplate;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private AssistantSettingsRepository settingsRepository;

    @Autowired
    private AgentPairingRepository pairingRepository;

    @Autowired
    private DeviceSessionRepository deviceSessionRepository;

    @BeforeEach
    void resetState() {
        deviceSessionRepository.deleteAll();
        pairingRepository.deleteAll();
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).orElseThrow();
        settings.setPasscodeHash(null);
        settings.setFailedPasscodeAttempts(0);
        settings.setPasscodeLockedUntil(null);
        settingsRepository.saveAndFlush(settings);
    }

    @Test
    void sixSessionsSeeDesktopOnlineAndEachSessionAndDeviceRemovesCleanly() throws Exception {
        // 1. Setup operator passcode and authenticate Session 1 (the paired Windows workstation)
        HttpHeaders setupHeaders = new HttpHeaders();
        setupHeaders.setContentType(MediaType.APPLICATION_JSON);
        ResponseEntity<JsonNode> setupRes = restTemplate.postForEntity(
                "/api/v1/auth/passcode/setup",
                new HttpEntity<>("{\"newPasscode\":\"739104\"}", setupHeaders),
                JsonNode.class
        );
        assertThat(setupRes.getStatusCode()).isEqualTo(HttpStatus.OK);

        List<SessionClient> sessions = new ArrayList<>();

        List<List<String>> devices = List.of(
                List.of("win-chrome-primary", "Windows, Pune, Maharashtra", "WINDOWS_PWA"),
                List.of("win-chrome-incognito", "Windows, Pune, Maharashtra", "WINDOWS_PWA"),
                List.of("win-edge-session", "Windows, Pune, Maharashtra", "WINDOWS_PWA"),
                List.of("android-pixel-8", "Pixel 8, Pune, Maharashtra", "ANDROID_MOBILE_PWA"),
                List.of("android-tab-s9", "Galaxy Tab S9, Pune, Maharashtra", "ANDROID_TABLET_PWA"),
                List.of("mac-safari-session", "Mac, Pune, Maharashtra", "OTHER")
        );

        for (List<String> dev : devices) {
            sessions.add(loginSession(dev.get(0), dev.get(1), dev.get(2)));
        }
        assertThat(sessions).hasSize(6);

        // 2. Pair Windows workstation on Session 1 and connect WebSocket relay
        SessionClient primary = sessions.get(0);
        ResponseEntity<JsonNode> pairRes = restTemplate.exchange(
                "/api/v1/agent/pairings",
                HttpMethod.POST,
                new HttpEntity<>("{\"deviceUid\":\"win-chrome-primary\",\"deviceLabel\":\"Windows Workstation\"}", primary.headers()),
                JsonNode.class
        );
        assertThat(pairRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String pairingId = pairRes.getBody().path("pairingId").asText();
        String pairingSecret = pairRes.getBody().path("pairingSecret").asText();

        CompletableFuture<Void> registeredAck = new CompletableFuture<>();
        HttpClient wsClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        WebSocket ws = wsClient.newWebSocketBuilder()
                .header("x-tejas-device-uid", "win-chrome-primary")
                .header("x-tejas-pairing-id", pairingId)
                .header("x-tejas-agent-secret", pairingSecret)
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/agent"), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        String msg = data.toString();
                        if (msg.contains("\"type\":\"ACK\"")) {
                            registeredAck.complete(null);
                        }
                        webSocket.request(1);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);
        ws.request(1);

        String registerPayload = objectMapper.writeValueAsString(Map.of(
                "type", "REGISTER",
                "deviceUid", "win-chrome-primary",
                "pairingId", pairingId,
                "capabilities", List.of("browser_media_control", "browser_search_site", "launch_app", "open_folder")
        ));
        ws.sendText(registerPayload, true).get(3, TimeUnit.SECONDS);
        registeredAck.get(5, TimeUnit.SECONDS);

        // 3. Verify ALL 6 sessions see Desktop: ONLINE
        for (SessionClient s : sessions) {
            ResponseEntity<JsonNode> statusRes = restTemplate.exchange(
                    "/api/v1/agent/status",
                    HttpMethod.GET,
                    new HttpEntity<>(s.headers()),
                    JsonNode.class
            );
            assertThat(statusRes.getStatusCode()).isEqualTo(HttpStatus.OK);
            assertThat(statusRes.getBody().path("statusCode").asText())
                    .as("Desktop status for %s (%s)", s.uid(), s.type())
                    .isEqualTo("ONLINE");
            assertThat(statusRes.getBody().path("agentReachable").asBoolean()).isTrue();
            assertThat(statusRes.getBody().path("agentMode").asText()).isEqualTo("REMOTE_RELAY");
            assertThat(statusRes.getBody().path("deviceAlias").asText()).isEqualTo("Windows Workstation");
        }

        // Verify 6 active sessions are listed before cleanup
        ResponseEntity<JsonNode> listBefore = restTemplate.exchange(
                "/api/v1/auth/sessions",
                HttpMethod.GET,
                new HttpEntity<>(primary.headers()),
                JsonNode.class
        );
        assertThat(listBefore.getBody()).hasSize(6);

        // 4. Remove all 5 other sessions via revoke-others and verify list drops to 1
        ResponseEntity<JsonNode> revokeOthersRes = restTemplate.exchange(
                "/api/v1/auth/sessions/revoke-others",
                HttpMethod.POST,
                new HttpEntity<>(primary.headers()),
                JsonNode.class
        );
        assertThat(revokeOthersRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(revokeOthersRes.getBody().path("revokedCount").asInt()).isEqualTo(5);

        ResponseEntity<JsonNode> listAfter = restTemplate.exchange(
                "/api/v1/auth/sessions",
                HttpMethod.GET,
                new HttpEntity<>(primary.headers()),
                JsonNode.class
        );
        assertThat(listAfter.getBody()).hasSize(1);
        assertThat(listAfter.getBody().get(0).path("sessionId").asText()).isEqualTo(primary.sessionId());

        // 5. Remove stale non-paired devices via /api/v1/devices/cleanup
        ResponseEntity<JsonNode> cleanupRes = restTemplate.exchange(
                "/api/v1/devices/cleanup",
                HttpMethod.POST,
                new HttpEntity<>(primary.headers()),
                JsonNode.class
        );
        assertThat(cleanupRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(cleanupRes.getBody().path("deletedCount").asInt()).isGreaterThanOrEqualTo(5);

        ResponseEntity<JsonNode> devicesAfter = restTemplate.exchange(
                "/api/v1/devices",
                HttpMethod.GET,
                new HttpEntity<>(primary.headers()),
                JsonNode.class
        );
        assertThat(devicesAfter.getBody().findValuesAsText("deviceUid"))
                .contains("win-chrome-primary")
                .doesNotContain(
                        "win-chrome-incognito",
                        "win-edge-session",
                        "android-pixel-8",
                        "android-tab-s9",
                        "mac-safari-session"
                );

        // Logout Session 1 and close WebSocket cleanly
        restTemplate.exchange("/api/v1/auth/logout", HttpMethod.POST, new HttpEntity<>(primary.headers()), JsonNode.class);
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(3, TimeUnit.SECONDS);
    }

    private SessionClient loginSession(String uid, String name, String type) throws Exception {
        HttpHeaders regHeaders = new HttpHeaders();
        regHeaders.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<JsonNode> loginRes = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new HttpEntity<>(objectMapper.writeValueAsString(Map.of(
                        "passcode", "739104",
                        "deviceUid", uid,
                        "deviceName", name,
                        "deviceType", type
                )), regHeaders),
                JsonNode.class
        );
        assertThat(loginRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        String cookie = loginRes.getHeaders().getFirst(HttpHeaders.SET_COOKIE).split(";", 2)[0];
        String csrf = loginRes.getBody().path("csrfToken").asText();
        String sessionId = loginRes.getBody().path("sessionId").asText();

        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setContentType(MediaType.APPLICATION_JSON);
        authHeaders.add(HttpHeaders.COOKIE, cookie);
        authHeaders.add("X-CSRF-Token", csrf);
        authHeaders.add("X-Device-Uid", uid);
        return new SessionClient(uid, name, type, authHeaders, sessionId);
    }

    private record SessionClient(String uid, String name, String type, HttpHeaders headers, String sessionId) {}
}
