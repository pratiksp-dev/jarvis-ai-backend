package com.jarvis.integration.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.agent.tool.ToolRegistry;
import com.jarvis.agent.tool.builtin.BrowserMediaControlTool;
import com.jarvis.agent.tool.builtin.BrowserSiteSearchTool;
import com.jarvis.agent.tool.builtin.SendAppPromptTool;
import com.jarvis.agent.tool.builtin.SystemSettingsTool;
import com.jarvis.integration.desktop.repository.AgentPairingRepository;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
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
class M4YouTubeRelayE2EIntegrationTest {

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
    private ToolRegistry toolRegistry;

    @Autowired
    private BrowserSiteSearchTool browserSiteSearchTool;

    @Autowired
    private BrowserMediaControlTool browserMediaControlTool;

    @Autowired
    private SystemSettingsTool systemSettingsTool;

    @Autowired
    private SendAppPromptTool sendAppPromptTool;

    @BeforeEach
    void resetState() {
        pairingRepository.deleteAll();
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).orElseThrow();
        settings.setPasscodeHash(null);
        settings.setFailedPasscodeAttempts(0);
        settings.setPasscodeLockedUntil(null);
        settingsRepository.saveAndFlush(settings);
    }

    @Test
    void verifiesAuthStatusCapabilityProbingYouTubePlaybackBluetoothAndAppPromptOverRelay() throws Exception {
        // 1. Setup passcode and log in via REST auth endpoints
        HttpHeaders jsonHeaders = new HttpHeaders();
        jsonHeaders.setContentType(MediaType.APPLICATION_JSON);

        ResponseEntity<String> setupRes = restTemplate.postForEntity(
                "/api/v1/auth/passcode/setup",
                new HttpEntity<>("{\"newPasscode\":\"tejas-m4-secret\"}", jsonHeaders),
                String.class
        );
        assertThat(setupRes.getStatusCode()).isEqualTo(HttpStatus.OK);

        ResponseEntity<String> loginRes = restTemplate.postForEntity(
                "/api/v1/auth/login",
                new HttpEntity<>("""
                        {
                          "passcode": "tejas-m4-secret",
                          "deviceUid": "win-m4-1",
                          "deviceName": "M4 Workstation",
                          "deviceType": "WINDOWS_PWA"
                        }
                        """, jsonHeaders),
                String.class
        );
        assertThat(loginRes.getStatusCode()).isEqualTo(HttpStatus.OK);
        String setCookie = loginRes.getHeaders().getFirst(HttpHeaders.SET_COOKIE);
        assertThat(setCookie).contains("TEJAS_SESSION=");
        String sessionCookie = setCookie.split(";", 2)[0];
        String csrfToken = objectMapper.readTree(loginRes.getBody()).get("csrfToken").asText();

        HttpHeaders authHeaders = new HttpHeaders();
        authHeaders.setContentType(MediaType.APPLICATION_JSON);
        authHeaders.add(HttpHeaders.COOKIE, sessionCookie);
        authHeaders.add("X-CSRF-Token", csrfToken);

        // 2. Before pairing: /api/v1/agent/status reports DESKTOP_AGENT_NOT_INSTALLED
        ResponseEntity<JsonNode> beforePairStatus = restTemplate.exchange(
                "/api/v1/agent/status",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                JsonNode.class
        );
        assertThat(beforePairStatus.getStatusCode()).isEqualTo(HttpStatus.OK);
        assertThat(beforePairStatus.getBody().path("statusCode").asText()).isEqualTo("DESKTOP_AGENT_NOT_INSTALLED");
        assertThat(beforePairStatus.getBody().path("paired").asBoolean()).isFalse();

        // 3. Create pairing credential and verify DESKTOP_AGENT_OFFLINE
        ResponseEntity<JsonNode> pairRes = restTemplate.exchange(
                "/api/v1/agent/pairings",
                HttpMethod.POST,
                new HttpEntity<>("{\"deviceUid\":\"win-m4-1\",\"deviceLabel\":\"M4 Laptop\"}", authHeaders),
                JsonNode.class
        );
        assertThat(pairRes.getStatusCode()).isEqualTo(HttpStatus.CREATED);
        String pairingId = pairRes.getBody().get("pairingId").asText();
        String pairingSecret = pairRes.getBody().get("pairingSecret").asText();

        ResponseEntity<JsonNode> offlineStatus = restTemplate.exchange(
                "/api/v1/agent/status",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                JsonNode.class
        );
        assertThat(offlineStatus.getBody().path("statusCode").asText()).isEqualTo("DESKTOP_AGENT_OFFLINE");
        assertThat(offlineStatus.getBody().path("paired").asBoolean()).isTrue();
        assertThat(offlineStatus.getBody().path("agentReachable").asBoolean()).isFalse();

        // 4. Connect authenticated WebSocket agent and register browser + system + prompt capabilities
        HttpClient wsClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        CompletableFuture<Void> registeredAck = new CompletableFuture<>();
        StringBuilder frameBuf = new StringBuilder();

        WebSocket ws = wsClient.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairingId)
                .header("x-tejas-agent-secret", pairingSecret)
                .header("x-tejas-device-uid", "win-m4-1")
                .buildAsync(URI.create("ws://localhost:" + port + "/ws/agent"), new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        frameBuf.append(data);
                        if (last) {
                            String raw = frameBuf.toString();
                            frameBuf.setLength(0);
                            handleRelayFrame(webSocket, raw, registeredAck);
                        }
                        webSocket.request(1);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);

        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "REGISTER",
                "pairingId", pairingId,
                "deviceUid", "win-m4-1",
                "capabilities", List.of(
                        "browser_search_site",
                        "browser_media_control",
                        "system_settings_action",
                        "send_app_prompt",
                        "read_screen"
                )
        )), true).get(5, TimeUnit.SECONDS);
        registeredAck.get(5, TimeUnit.SECONDS);

        // 5. Verify /api/v1/agent/status distinguishes ONLINE vs DESKTOP_TOOL_NOT_REGISTERED
        ResponseEntity<JsonNode> onlineMedia = restTemplate.exchange(
                "/api/v1/agent/status?capability=browser_media_control",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                JsonNode.class
        );
        assertThat(onlineMedia.getBody().path("statusCode").asText()).isEqualTo("ONLINE");
        assertThat(onlineMedia.getBody().path("capabilityAvailable").asBoolean()).isTrue();
        assertThat(onlineMedia.getBody().path("agentMode").asText()).isEqualTo("REMOTE_RELAY");

        ResponseEntity<JsonNode> missingCap = restTemplate.exchange(
                "/api/v1/agent/status?capability=nonexistent_capability",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                JsonNode.class
        );
        assertThat(missingCap.getBody().path("statusCode").asText()).isEqualTo("DESKTOP_TOOL_NOT_REGISTERED");
        assertThat(missingCap.getBody().path("capabilityAvailable").asBoolean()).isFalse();
        assertThat(missingCap.getBody().path("agentReachable").asBoolean()).isTrue();

        // 6. Verify ToolRegistry includes the M4 tools and execute YouTube + Bluetooth + Antigravity prompt over relay
        assertThat(toolRegistry.find("send_app_prompt")).isPresent();
        ToolContext ctx = new ToolContext(1L, 1L, "win-m4-1", null, null, null, "local-owner");

        ToolExecutionResult ytHome = browserSiteSearchTool.execute(ctx, Map.of("site", "youtube"));
        assertThat(ytHome.success()).isTrue();
        assertThat(ytHome.data().get("url")).isEqualTo("https://www.youtube.com/");
        assertThat(ytHome.data().get("screenInspected")).isEqualTo(false);

        ToolExecutionResult ytSearch = browserSiteSearchTool.execute(ctx, Map.of("site", "youtube", "query", "Kesariya"));
        assertThat(ytSearch.success()).isTrue();
        assertThat(ytSearch.data().get("searchBoxSubmitted")).isEqualTo(true);
        assertThat(ytSearch.data().get("url")).isEqualTo("https://www.youtube.com/results?search_query=Kesariya");

        ToolExecutionResult ytPlay = browserMediaControlTool.execute(ctx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(ytPlay.success()).isTrue();
        assertThat(ytPlay.data().get("playbackStarted")).isEqualTo(true);
        assertThat(ytPlay.data().get("playbackVerified")).isEqualTo(true);
        assertThat(ytPlay.data().get("screenInspected")).isEqualTo(false);

        ToolExecutionResult btOn = systemSettingsTool.execute(ctx, Map.of("action", "toggle_bluetooth", "state", "on"));
        assertThat(btOn.success()).isTrue();
        assertThat(btOn.data().get("toggled")).isEqualTo(true);

        ToolExecutionResult appPrompt = sendAppPromptTool.execute(ctx, Map.of(
                "appName", "Antigravity",
                "prompt", "Add unit tests",
                "submit", true
        ));
        assertThat(appPrompt.success()).isTrue();
        assertThat(appPrompt.data().get("pasted")).isEqualTo(true);
        assertThat(appPrompt.data().get("submitted")).isEqualTo(true);

        // 7. Disconnect WebSocket agent -> status becomes DESKTOP_AGENT_OFFLINE and tool fails honestly
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "disconnect").get(5, TimeUnit.SECONDS);
        Thread.sleep(150);

        ResponseEntity<JsonNode> disconnectedStatus = restTemplate.exchange(
                "/api/v1/agent/status",
                HttpMethod.GET,
                new HttpEntity<>(authHeaders),
                JsonNode.class
        );
        assertThat(disconnectedStatus.getBody().path("statusCode").asText()).isEqualTo("DESKTOP_AGENT_OFFLINE");

        ToolExecutionResult afterDisconnect = browserMediaControlTool.execute(ctx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(afterDisconnect.success()).isFalse();
        assertThat(afterDisconnect.data().get("statusCode")).isEqualTo("DESKTOP_AGENT_OFFLINE");
    }

    private void handleRelayFrame(WebSocket ws, String raw, CompletableFuture<Void> registeredAck) {
        try {
            JsonNode msg = objectMapper.readTree(raw);
            String type = msg.path("type").asText("");
            if ("ACK".equalsIgnoreCase(type) && "REGISTER".equalsIgnoreCase(msg.path("messageType").asText(""))) {
                registeredAck.complete(null);
                return;
            }
            if (!"COMMAND".equalsIgnoreCase(type)) {
                return;
            }
            String callId = msg.path("callId").asText("");
            String action = msg.path("action").asText("");
            JsonNode params = msg.path("params");

            ws.sendText(objectMapper.writeValueAsString(Map.of("type", "COMMAND_ACK", "callId", callId)), true);

            Map<String, Object> result = switch (action) {
                case "browser_search_site" -> {
                    String q = params.path("query").asText("");
                    yield q.isBlank()
                            ? Map.of("site", "YouTube", "url", "https://www.youtube.com/", "domainVerified", true, "searchBoxSubmitted", false, "screenInspected", false)
                            : Map.of("site", "YouTube", "query", q, "url", "https://www.youtube.com/results?search_query=" + q, "domainVerified", true, "searchBoxSubmitted", true, "screenInspected", false);
                }
                case "browser_media_control" -> Map.of(
                        "action", params.path("action").asText("play"),
                        "query", params.path("query").asText(""),
                        "url", "https://www.youtube.com/watch?v=m4-e2e",
                        "playbackStarted", true,
                        "playbackVerified", true,
                        "autoSkipAdsEnabled", true,
                        "screenInspected", false
                );
                case "system_settings_action" -> Map.of(
                        "action", params.path("action").asText(""),
                        "toggled", true,
                        "state", params.path("state").asText("on"),
                        "message", "Turned Bluetooth on."
                );
                case "send_app_prompt" -> Map.of(
                        "action", "send_app_prompt",
                        "appName", params.path("appName").asText("Antigravity"),
                        "windowTitle", "jarvis - Antigravity",
                        "verifiedForeground", true,
                        "pasted", true,
                        "submitted", params.path("submit").asBoolean(false)
                );
                default -> Map.of("ok", true);
            };

            ws.sendText(objectMapper.writeValueAsString(Map.of(
                    "type", "RESULT",
                    "callId", callId,
                    "ok", true,
                    "result", result
            )), true);
        } catch (Exception ex) {
            registeredAck.completeExceptionally(ex);
        }
    }
}
