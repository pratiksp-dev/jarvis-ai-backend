package com.jarvis.integration.desktop;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.agent.tool.builtin.BrowserMediaControlTool;
import com.jarvis.agent.tool.builtin.BrowserOpenSearchTool;
import com.jarvis.agent.tool.builtin.DesktopDeleteFileTool;
import com.jarvis.agent.tool.builtin.DesktopZipTool;
import com.jarvis.device.dto.DeviceRegistrationRequest;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.device.service.DeviceService;
import com.jarvis.integration.desktop.dto.CreatePairingRequest;
import com.jarvis.integration.desktop.dto.CreatePairingResponse;
import com.jarvis.integration.desktop.model.DesktopAgentErrorCode;
import com.jarvis.integration.desktop.repository.AgentPairingRepository;
import com.jarvis.integration.desktop.service.AgentPairingService;
import com.jarvis.integration.desktop.service.AgentRelayRegistry;
import com.jarvis.integration.desktop.service.CompositeWindowsAgentClient;
import com.jarvis.integration.desktop.service.WebSocketWindowsAgentClient;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.LinkedBlockingQueue;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicInteger;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.security.enabled=true",
                "app.windows-agent.enabled=true",
                "app.windows-agent.relay-enabled=true",
                "app.windows-agent.local-loopback-enabled=false",
                "app.windows-agent.timeout-ms=1200"
        }
)
@ActiveProfiles("test")
class M3CommandRoutingAndTaxonomyIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private AgentPairingService pairingService;

    @Autowired
    private AgentPairingRepository pairingRepository;

    @Autowired
    private DeviceRepository deviceRepository;

    @Autowired
    private DeviceService deviceService;

    @Autowired
    private AgentRelayRegistry relayRegistry;

    @Autowired
    private CompositeWindowsAgentClient compositeClient;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private BrowserMediaControlTool mediaTool;

    @Autowired
    private BrowserOpenSearchTool openSearchTool;

    @Autowired
    private DesktopZipTool zipTool;

    @Autowired
    private DesktopDeleteFileTool deleteTool;

    @BeforeEach
    void cleanPairingsAndDevices() {
        pairingRepository.deleteAll();
    }

    @Test
    void enforcesDisabledNotInstalledNotPairedOfflineAndLocalLoopbackRouting() {
        ToolContext ctx = new ToolContext(1L, 1L, "android-phone-1", null, null, null, null, "owner-m3");

        WebSocketWindowsAgentClient stubLoopback = new WebSocketWindowsAgentClient(
                true, "ws://127.0.0.1:8765", "pair-tok", 1000L, objectMapper
        ) {
            @Override
            public boolean isReachable() {
                return true;
            }

            @Override
            public Map<String, Object> invoke(String action, Map<String, Object> params) {
                return Map.of("action", "play", "playbackStarted", true, "url", "https://www.youtube.com/watch?v=test");
            }
        };

        // 1. Companion disabled -> DESKTOP_COMPANION_DISABLED
        CompositeWindowsAgentClient disabledClient = new CompositeWindowsAgentClient(
                false, true, false, 1000L,
                stubLoopback, relayRegistry, pairingRepository, deviceRepository
        );
        ToolExecutionResult disabledRes = new BrowserMediaControlTool(disabledClient)
                .execute(ctx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(disabledRes.success()).isFalse();
        assertThat(disabledRes.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_COMPANION_DISABLED.name());

        // 2. No pairings exist -> DESKTOP_AGENT_NOT_INSTALLED
        ToolExecutionResult notInstalled = mediaTool.execute(ctx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(notInstalled.success()).isFalse();
        assertThat(notInstalled.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_AGENT_NOT_INSTALLED.name());

        // 3. Windows device registered with no pairing for operator -> DESKTOP_AGENT_NOT_INSTALLED
        deviceService.registerOrUpdate(new DeviceRegistrationRequest("win-unpaired-1", "Unpaired PC", DeviceType.WINDOWS_PWA));
        ToolContext winUnpairedCtx = new ToolContext(1L, 2L, "win-unpaired-1", null, null, null, null, "owner-m3");
        ToolExecutionResult notPaired = mediaTool.execute(winUnpairedCtx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(notPaired.success()).isFalse();
        assertThat(notPaired.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_AGENT_NOT_INSTALLED.name());

        // 4. Pairing created, agent offline -> DESKTOP_AGENT_OFFLINE
        pairingService.createPairing(new CreatePairingRequest("win-paired-1", "Paired PC", "owner-m3"));
        ToolContext pairedOwnerCtx = new ToolContext(1L, 3L, "win-paired-1", null, null, null, null, "owner-m3");
        ToolExecutionResult offlineRes = mediaTool.execute(pairedOwnerCtx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(offlineRes.success()).isFalse();
        assertThat(offlineRes.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE.name());
        assertThat(offlineRes.data()).containsEntry("agentMode", "REMOTE_RELAY");

        // 5. Local loopback routing works cleanly when configured for local dev
        CompositeWindowsAgentClient localClient = new CompositeWindowsAgentClient(
                true, false, true, 1000L,
                stubLoopback, relayRegistry, pairingRepository, deviceRepository
        );
        ToolExecutionResult localRes = new BrowserMediaControlTool(localClient)
                .execute(pairedOwnerCtx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(localRes.success()).isTrue();
        assertThat(localRes.verified()).isTrue();
        assertThat(localRes.data())
                .containsEntry("statusCode", "VERIFIED")
                .containsEntry("agentMode", "LOCAL_LOOPBACK")
                .containsEntry("executionStatus", "VERIFIED");
    }

    @Test
    void enforcesRemoteRoutingOwnershipIsolationCapabilityCheckLifecycleFailuresAckWithoutResultAndRevocation() throws Exception {
        CreatePairingResponse pairing = pairingService.createPairing(
                new CreatePairingRequest("win-owner-a", "Workstation Alpha", "owner-a")
        );

        URI wsUri = URI.create("ws://localhost:" + port + "/ws/agent");
        HttpClient httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        BlockingQueue<String> incoming = new LinkedBlockingQueue<>();
        StringBuilder frameBuf = new StringBuilder();
        AtomicInteger executionMode = new AtomicInteger(0);
        // 0 = normal ack+result (+ late duplicate check), 1 = action failed, 2 = ack only then timeout, 3 = ack then disconnect

        WebSocket ws = httpClient.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairing.pairingId())
                .header("x-tejas-agent-secret", pairing.pairingSecret())
                .header("x-tejas-device-uid", "win-owner-a")
                .buildAsync(wsUri, new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        frameBuf.append(data);
                        if (last) {
                            String raw = frameBuf.toString();
                            frameBuf.setLength(0);
                            incoming.add(raw);
                            handleAgentFrame(webSocket, raw, executionMode.get());
                        }
                        webSocket.request(1);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);

        try {
            // Register ONLY browser_media_control + browser_open_url (omit create_zip intentionally!)
            ws.sendText(objectMapper.writeValueAsString(Map.of(
                    "type", "REGISTER",
                    "pairingId", pairing.pairingId(),
                    "deviceUid", "win-owner-a",
                    "capabilities", List.of("browser_media_control", "browser_open_url")
            )), true).get(5, TimeUnit.SECONDS);

            JsonNode regAck = objectMapper.readTree(incoming.poll(5, TimeUnit.SECONDS));
            assertThat(regAck.path("type").asText()).isEqualTo("ACK");

            // Balanced Intelligent Autonomy preserved: destructive tool requires approval
            assertThat(deleteTool.riskLevel()).isEqualTo(ToolRiskLevel.SENSITIVE_PRIVILEGED);

            // 1. Android device belonging to same owner-a routes cleanly to Workstation Alpha over REMOTE_RELAY
            deviceService.registerOrUpdate(new DeviceRegistrationRequest("android-owner-a", "Pixel Phone", DeviceType.ANDROID_MOBILE_PWA));
            ToolContext androidOwnerA = new ToolContext(1L, 10L, "android-owner-a", null, null, null, null, "owner-a");
            ToolExecutionResult okRes = mediaTool.execute(androidOwnerA, Map.of("action", "play", "query", "Kesariya"));
            assertThat(okRes.success()).isTrue();
            assertThat(okRes.verified()).isTrue();
            assertThat(okRes.data())
                    .containsEntry("statusCode", "VERIFIED")
                    .containsEntry("agentMode", "REMOTE_RELAY")
                    .containsEntry("deviceAlias", "Workstation Alpha")
                    .containsEntry("acknowledged", true)
                    .containsEntry("executed", true)
                    .containsEntry("verified", true);
            assertThat(okRes.data().get("callId")).isNotNull();

            // Check diagnostic /agent/status shape
            Map<String, Object> status = compositeClient.getDiagnosticStatus(androidOwnerA);
            assertThat(status)
                    .containsEntry("agentReachable", true)
                    .containsEntry("statusCode", "ONLINE")
                    .containsEntry("agentMode", "REMOTE_RELAY")
                    .containsEntry("deviceAlias", "Workstation Alpha")
                    .containsEntry("loopbackOnly", false);

            // 2. Cross-device & cross-user isolation
            ToolContext differentOwner = new ToolContext(2L, 11L, "android-owner-b", null, null, null, null, "owner-b");
            ToolExecutionResult crossOwnerRes = mediaTool.execute(differentOwner, Map.of("action", "play", "query", "Kesariya"));
            assertThat(crossOwnerRes.success()).isFalse();
            assertThat(crossOwnerRes.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED.name());

            // New browser session belonging to the same operator (owner-a) resolves to owner-a's online paired workstation
            deviceService.registerOrUpdate(new DeviceRegistrationRequest("win-other-pc", "New Browser Session", DeviceType.WINDOWS_PWA));
            ToolContext otherWinCtx = new ToolContext(2L, 12L, "win-other-pc", null, null, null, null, "owner-a");
            ToolExecutionResult sameOwnerSessionRes = mediaTool.execute(otherWinCtx, Map.of("action", "play", "query", "Kesariya"));
            assertThat(sameOwnerSessionRes.success()).isTrue();

            // 3. Unsupported / unregistered capability -> DESKTOP_TOOL_NOT_REGISTERED
            ToolExecutionResult unregisteredRes = zipTool.execute(androidOwnerA, Map.of("operation", "create", "sourcePath", "Desktop/jarvis"));
            assertThat(unregisteredRes.success()).isFalse();
            assertThat(unregisteredRes.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_TOOL_NOT_REGISTERED.name());

            // 4. Parameter permission check rejects javascript: URL
            ToolExecutionResult badUrlRes = openSearchTool.execute(androidOwnerA, Map.of("url", "javascript:alert(1)"));
            assertThat(badUrlRes.success()).isFalse();
            assertThat(badUrlRes.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_ACTION_FAILED.name());

            // 5. Agent execution failure -> DESKTOP_ACTION_FAILED
            executionMode.set(1);
            ToolExecutionResult failedRes = mediaTool.execute(androidOwnerA, Map.of("action", "play", "query", "Kesariya"));
            assertThat(failedRes.success()).isFalse();
            assertThat(failedRes.verified()).isFalse();
            assertThat(failedRes.data())
                    .containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_ACTION_FAILED.name())
                    .containsEntry("acknowledged", true);

            // 6. No false success after ACK without RESULT (timeout -> ACKNOWLEDGED_WITHOUT_RESULT)
            executionMode.set(2);
            ToolExecutionResult timeoutAfterAck = mediaTool.execute(androidOwnerA, Map.of("action", "play", "query", "Kesariya"));
            assertThat(timeoutAfterAck.success()).isFalse();
            assertThat(timeoutAfterAck.verified()).isFalse();
            assertThat(timeoutAfterAck.data())
                    .containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_ACTION_FAILED.name())
                    .containsEntry("executionStatus", "ACKNOWLEDGED_WITHOUT_RESULT")
                    .containsEntry("acknowledged", true)
                    .containsEntry("verified", false);

            // 7. Disconnect mid-execution after ACK -> DESKTOP_AGENT_OFFLINE & ACKNOWLEDGED_WITHOUT_RESULT
            executionMode.set(3);
            ToolExecutionResult disconnectAfterAck = mediaTool.execute(androidOwnerA, Map.of("action", "play", "query", "Kesariya"));
            assertThat(disconnectAfterAck.success()).isFalse();
            assertThat(disconnectAfterAck.verified()).isFalse();
            assertThat(disconnectAfterAck.data())
                    .containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE.name())
                    .containsEntry("executionStatus", "ACKNOWLEDGED_WITHOUT_RESULT")
                    .containsEntry("acknowledged", true);

            // 8. Revoked pairing -> DESKTOP_AGENT_NOT_PAIRED
            pairingService.revokePairing(pairing.pairingId());
            ToolExecutionResult revokedRes = mediaTool.execute(androidOwnerA, Map.of("action", "play", "query", "Kesariya"));
            assertThat(revokedRes.success()).isFalse();
            assertThat(revokedRes.data()).containsEntry("statusCode", DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED.name());
        } finally {
            try {
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(2, TimeUnit.SECONDS);
            } catch (Exception ignored) {
                // Already disconnected in scenario 7
            }
        }
    }

    private void handleAgentFrame(WebSocket ws, String raw, int mode) {
        try {
            JsonNode msg = objectMapper.readTree(raw);
            if (!"COMMAND".equals(msg.path("type").asText())) {
                return;
            }
            String callId = msg.path("callId").asText();
            ws.sendText(objectMapper.writeValueAsString(Map.of("type", "COMMAND_ACK", "callId", callId)), true);

            if (mode == 0) {
                Map<String, Object> resultFrame = Map.of(
                        "type", "RESULT",
                        "callId", callId,
                        "ok", true,
                        "result", Map.of("action", "play", "playbackStarted", true, "url", "https://www.youtube.com/watch?v=BddP6PYo2gs")
                );
                ws.sendText(objectMapper.writeValueAsString(resultFrame), true);
                // Send duplicate RESULT immediately to verify replay protection accepts cleanly only once
                ws.sendText(objectMapper.writeValueAsString(resultFrame), true);
            } else if (mode == 1) {
                ws.sendText(objectMapper.writeValueAsString(Map.of(
                        "type", "RESULT",
                        "callId", callId,
                        "ok", false,
                        "error", "Simulated YouTube tab failure"
                )), true);
            } else if (mode == 2) {
                // Intentionally send ACK only (no RESULT) -> tests timeout & no-false-success
            } else if (mode == 3) {
                // Intentionally disconnect immediately after ACK without sending RESULT
                ws.sendClose(WebSocket.NORMAL_CLOSURE, "Network dropped");
            }
        } catch (Exception ignored) {
            // Test helper ignores async send close races
        }
    }
}
