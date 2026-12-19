package com.jarvis.integration.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.agent.tool.ToolRegistry;
import com.jarvis.device.model.DeviceType;
import com.jarvis.integration.desktop.dto.CreatePairingRequest;
import com.jarvis.integration.desktop.dto.CreatePairingResponse;
import com.jarvis.integration.desktop.service.AgentPairingService;
import com.jarvis.integration.desktop.service.AgentRelayRegistry;
import com.jarvis.integration.desktop.service.DesktopAgentException;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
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
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.web.server.LocalServerPort;
import org.springframework.test.context.ActiveProfiles;

@SpringBootTest(
        webEnvironment = SpringBootTest.WebEnvironment.RANDOM_PORT,
        properties = {
                "app.security.enabled=true",
                "app.windows-agent.relay-enabled=true",
                "app.windows-agent.local-loopback-enabled=false",
                "app.windows-agent.heartbeat-timeout-seconds=30"
        }
)
@ActiveProfiles("test")
class MobileCompanionRelayIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private AgentPairingService pairingService;

    @Autowired
    private AgentRelayRegistry relayRegistry;

    @Autowired
    private WindowsAgentClient agentClient;

    @Autowired
    private ToolRegistry toolRegistry;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void registersAndroidMobileCompanionAndEnforcesApprovalValidationAndRelayDispatch() throws Exception {
        CreatePairingResponse pairing = pairingService.createPairing(
                new CreatePairingRequest("pixel-10-pro-xl-1", "Google Pixel 10 Pro XL", "mobile-owner", DeviceType.ANDROID_MOBILE_COMPANION)
        );

        URI wsUri = URI.create("ws://localhost:" + port + "/ws/agent");
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        BlockingQueue<String> incoming = new LinkedBlockingQueue<>();
        StringBuilder frameBuf = new StringBuilder();

        WebSocket ws = client.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairing.pairingId())
                .header("x-tejas-agent-secret", pairing.pairingSecret())
                .header("x-tejas-device-uid", "pixel-10-pro-xl-1")
                .buildAsync(wsUri, new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        frameBuf.append(data);
                        if (last) {
                            incoming.add(frameBuf.toString());
                            frameBuf.setLength(0);
                        }
                        webSocket.request(1);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);

        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "REGISTER",
                "pairingId", pairing.pairingId(),
                "deviceUid", "pixel-10-pro-xl-1",
                "capabilities", List.of(
                        "phone_launch_app",
                        "phone_youtube_control",
                        "phone_media_control",
                        "phone_set_alarm",
                        "phone_search_contacts",
                        "phone_place_call",
                        "phone_whatsapp_message",
                        "phone_check_permissions",
                        "phone_get_device_info",
                        "shell_exec"
                )
        )), true).get(5, TimeUnit.SECONDS);

        JsonNode registerAck = objectMapper.readTree(incoming.poll(5, TimeUnit.SECONDS));
        assertThat(registerAck.path("type").asText()).isEqualTo("ACK");
        assertThat(relayRegistry.hasCapability(pairing.pairingId(), "phone_whatsapp_message")).isTrue();
        assertThat(relayRegistry.hasCapability(pairing.pairingId(), "phone_place_call")).isTrue();
        assertThat(relayRegistry.hasCapability(pairing.pairingId(), "phone_get_device_info")).isTrue();
        assertThat(relayRegistry.hasCapability(pairing.pairingId(), "shell_exec")).isFalse();

        // Risk level & registration checks
        AgentTool callTool = toolRegistry.find("phone_place_call").orElseThrow();
        AgentTool whatsappTool = toolRegistry.find("phone_whatsapp_message").orElseThrow();
        AgentTool alarmTool = toolRegistry.find("phone_set_alarm").orElseThrow();
        AgentTool ytTool = toolRegistry.find("phone_youtube_control").orElseThrow();
        assertThat(callTool.riskLevel()).isEqualTo(ToolRiskLevel.EXTERNAL_COMMUNICATION);
        assertThat(whatsappTool.riskLevel()).isEqualTo(ToolRiskLevel.EXTERNAL_COMMUNICATION);
        assertThat(alarmTool.riskLevel()).isEqualTo(ToolRiskLevel.LOW_REVERSIBLE);
        assertThat(ytTool.riskLevel()).isEqualTo(ToolRiskLevel.LOW_REVERSIBLE);

        ToolContext ctx = new ToolContext(1L, 1L, "pixel-10-pro-xl-1", null, null, null, "Asia/Kolkata", "mobile-owner");

        // Ambiguous alarm time asks for clarification locally without dispatching
        ToolExecutionResult ambiguousAlarm = alarmTool.execute(ctx, Map.of("action", "set_alarm", "isAmbiguous", true));
        assertThat(ambiguousAlarm.success()).isFalse();
        assertThat(ambiguousAlarm.data()).containsEntry("needsClarification", true);

        // Parameter validation rejects invalid volume and invalid alarm hour
        assertThatThrownBy(() -> agentClient.invoke(ctx, "phone_media_control", Map.of("action", "set_volume", "level", 150)))
                .isInstanceOf(DesktopAgentException.class);
        assertThatThrownBy(() -> agentClient.invoke(ctx, "phone_set_alarm", Map.of("action", "set_alarm", "hour", 25, "minute", 0)))
                .isInstanceOf(DesktopAgentException.class);

        // Simulated mobile agent responder thread for COMMAND frames
        Thread responder = new Thread(() -> {
            try {
                for (int i = 0; i < 2; i++) {
                    String raw = incoming.poll(5, TimeUnit.SECONDS);
                    if (raw == null) break;
                    JsonNode cmd = objectMapper.readTree(raw);
                    String callId = cmd.path("callId").asText();
                    String action = cmd.path("action").asText();
                    ws.sendText(objectMapper.writeValueAsString(Map.of(
                            "type", "COMMAND_ACK",
                            "callId", callId
                    )), true).get(5, TimeUnit.SECONDS);

                    Map<String, Object> resultPayload = "phone_whatsapp_message".equals(action)
                            ? Map.of(
                                    "state", "prepared",
                                    "recipient", "Aarav",
                                    "phoneNumber", "+919876543210",
                                    "preparedMessage", "Running 10 minutes late",
                                    "message", "Prepared WhatsApp message to Aarav (+919876543210): Running 10 minutes late"
                            )
                            : Map.of(
                                    "accepted", true,
                                    "verified", true,
                                    "message", "Alarm set for 07:30."
                            );

                    ws.sendText(objectMapper.writeValueAsString(Map.of(
                            "type", "RESULT",
                            "callId", callId,
                            "ok", true,
                            "result", resultPayload
                    )), true).get(5, TimeUnit.SECONDS);
                }
            } catch (Exception ignored) {
            }
        });
        responder.start();

        ToolExecutionResult waPrep = whatsappTool.prepareForApproval(ctx, Map.of(
                "recipient", "Aarav",
                "message", "Running 10 minutes late"
        ));
        assertThat(waPrep.success()).isTrue();
        assertThat(waPrep.data()).containsEntry("state", "prepared");

        ToolExecutionResult alarmResult = alarmTool.execute(ctx, Map.of(
                "action", "set_alarm",
                "hour", 7,
                "minute", 30,
                "label", "Morning Standup"
        ));
        assertThat(alarmResult.success()).isTrue();
        assertThat(alarmResult.verified()).isTrue();

        responder.join(5000);
        ws.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(5, TimeUnit.SECONDS);
    }

    @Test
    void routesPhoneAndDesktopActionsIndependentlyWhenWindowsAndAndroidAreBothOnline() throws Exception {
        CreatePairingResponse winPairing = pairingService.createPairing(
                new CreatePairingRequest("win-dual-1", "Windows Workstation", "dual-owner", DeviceType.WINDOWS_PWA)
        );
        CreatePairingResponse androidPairing = pairingService.createPairing(
                new CreatePairingRequest("android-dual-1", "Google Pixel 10 Pro XL", "dual-owner", DeviceType.ANDROID_MOBILE_COMPANION)
        );

        URI wsUri = URI.create("ws://localhost:" + port + "/ws/agent");
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
        BlockingQueue<String> winIncoming = new LinkedBlockingQueue<>();
        BlockingQueue<String> androidIncoming = new LinkedBlockingQueue<>();

        WebSocket winWs = connectAndRegister(client, wsUri, winPairing, "win-dual-1", List.of("browser_open_url"), winIncoming);
        WebSocket androidWs = connectAndRegister(client, wsUri, androidPairing, "android-dual-1", List.of("phone_media_control"), androidIncoming);

        assertThat(relayRegistry.isOnline(winPairing.pairingId())).isTrue();
        assertThat(relayRegistry.isOnline(androidPairing.pairingId())).isTrue();

        // Responder for Windows (expects browser_open_url even when caller context is android-dual-1)
        Thread winResponder = startSingleCommandResponder(winWs, winIncoming, Map.of("opened", true));
        // Responder for Android (expects phone_media_control even when caller context is win-dual-1)
        Thread androidResponder = startSingleCommandResponder(androidWs, androidIncoming, Map.of("verified", true));

        ToolContext fromWindowsCtx = new ToolContext(2L, 2L, "win-dual-1", null, null, null, "Asia/Kolkata", "dual-owner");
        Map<String, Object> phoneRes = agentClient.invoke(fromWindowsCtx, "phone_media_control", Map.of("action", "pause"));
        assertThat(phoneRes).containsEntry("deviceId", androidPairing.pairingId());

        ToolContext fromAndroidCtx = new ToolContext(2L, 3L, "android-dual-1", null, null, null, "Asia/Kolkata", "dual-owner");
        Map<String, Object> winRes = agentClient.invoke(fromAndroidCtx, "browser_open_url", Map.of("url", "https://example.com"));
        assertThat(winRes).containsEntry("deviceId", winPairing.pairingId());

        winResponder.join(5000);
        androidResponder.join(5000);

        // Disconnecting Android does not affect Windows online status.
        androidWs.sendClose(WebSocket.NORMAL_CLOSURE, "android-sleep").get(5, TimeUnit.SECONDS);
        Thread.sleep(100);
        assertThat(relayRegistry.isOnline(androidPairing.pairingId())).isFalse();
        assertThat(relayRegistry.isOnline(winPairing.pairingId())).isTrue();

        winWs.sendClose(WebSocket.NORMAL_CLOSURE, "done").get(5, TimeUnit.SECONDS);
    }

    private WebSocket connectAndRegister(
            HttpClient client,
            URI wsUri,
            CreatePairingResponse pairing,
            String deviceUid,
            List<String> capabilities,
            BlockingQueue<String> incoming
    ) throws Exception {
        StringBuilder frameBuf = new StringBuilder();
        WebSocket ws = client.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairing.pairingId())
                .header("x-tejas-agent-secret", pairing.pairingSecret())
                .header("x-tejas-device-uid", deviceUid)
                .buildAsync(wsUri, new WebSocket.Listener() {
                    @Override
                    public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                        frameBuf.append(data);
                        if (last) {
                            incoming.add(frameBuf.toString());
                            frameBuf.setLength(0);
                        }
                        webSocket.request(1);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);

        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "REGISTER",
                "pairingId", pairing.pairingId(),
                "deviceUid", deviceUid,
                "capabilities", capabilities
        )), true).get(5, TimeUnit.SECONDS);
        JsonNode ack = objectMapper.readTree(incoming.poll(5, TimeUnit.SECONDS));
        assertThat(ack.path("type").asText()).isEqualTo("ACK");
        return ws;
    }

    private Thread startSingleCommandResponder(
            WebSocket ws,
            BlockingQueue<String> incoming,
            Map<String, Object> resultPayload
    ) {
        Thread t = new Thread(() -> {
            try {
                String raw = incoming.poll(5, TimeUnit.SECONDS);
                if (raw == null) return;
                JsonNode cmd = objectMapper.readTree(raw);
                String callId = cmd.path("callId").asText();
                ws.sendText(objectMapper.writeValueAsString(Map.of(
                        "type", "COMMAND_ACK",
                        "callId", callId
                )), true).get(5, TimeUnit.SECONDS);
                ws.sendText(objectMapper.writeValueAsString(Map.of(
                        "type", "RESULT",
                        "callId", callId,
                        "ok", true,
                        "result", resultPayload
                )), true).get(5, TimeUnit.SECONDS);
            } catch (Exception ignored) {
            }
        });
        t.start();
        return t;
    }
}
