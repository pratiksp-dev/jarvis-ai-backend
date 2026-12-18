package com.jarvis.integration.desktop;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.integration.desktop.dto.CreatePairingRequest;
import com.jarvis.integration.desktop.dto.CreatePairingResponse;
import com.jarvis.integration.desktop.service.AgentPairingService;
import com.jarvis.integration.desktop.service.AgentRelayRegistry;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.concurrent.BlockingQueue;
import java.util.concurrent.CompletableFuture;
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
                "app.windows-agent.heartbeat-timeout-seconds=30"
        }
)
@ActiveProfiles("test")
class M1AgentWebSocketRelayIntegrationTest {

    @LocalServerPort
    private int port;

    @Autowired
    private AgentPairingService pairingService;

    @Autowired
    private AgentRelayRegistry relayRegistry;

    @Autowired
    private ObjectMapper objectMapper;

    @Test
    void enforcesAuthenticatedWebSocketRelayProtocolHeartbeatCorrelationAndImmediateRevocation() throws Exception {
        CreatePairingResponse pairing = pairingService.createPairing(
                new CreatePairingRequest("win-relay-1", "Test Relay PC")
        );

        URI wsUri = URI.create("ws://localhost:" + port + "/ws/agent");
        HttpClient client = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();

        // 1. Invalid secret or query-string secret must be rejected before WebSocket open
        assertThatThrownBy(() -> client.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairing.pairingId())
                .header("x-tejas-agent-secret", "wrong-secret")
                .buildAsync(wsUri, new WebSocket.Listener() {})
                .get(5, TimeUnit.SECONDS))
                .isNotNull();

        assertThatThrownBy(() -> client.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairing.pairingId())
                .header("x-tejas-agent-secret", pairing.pairingSecret())
                .buildAsync(URI.create(wsUri + "?secret=leaked"), new WebSocket.Listener() {})
                .get(5, TimeUnit.SECONDS))
                .isNotNull();

        // 2. Valid pairing connects cleanly
        BlockingQueue<String> incoming = new LinkedBlockingQueue<>();
        CompletableFuture<Integer> closeStatus = new CompletableFuture<>();
        StringBuilder frameBuf = new StringBuilder();

        WebSocket ws = client.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairing.pairingId())
                .header("x-tejas-agent-secret", pairing.pairingSecret())
                .header("x-tejas-device-uid", "win-relay-1")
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

                    @Override
                    public CompletionStage<?> onClose(WebSocket webSocket, int statusCode, String reason) {
                        closeStatus.complete(statusCode);
                        return null;
                    }
                })
                .get(5, TimeUnit.SECONDS);

        // 3. REGISTER filters out non-allowlisted capabilities (e.g. arbitrary shell_exec)
        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "REGISTER",
                "pairingId", pairing.pairingId(),
                "deviceUid", "win-relay-1",
                "capabilities", List.of("browser_media_control", "shell_exec", "launch_app")
        )), true).get(5, TimeUnit.SECONDS);

        JsonNode registerAck = objectMapper.readTree(incoming.poll(5, TimeUnit.SECONDS));
        assertThat(registerAck.path("type").asText()).isEqualTo("ACK");
        assertThat(registerAck.path("messageType").asText()).isEqualTo("REGISTER");
        assertThat(relayRegistry.isOnline(pairing.pairingId())).isTrue();
        assertThat(relayRegistry.hasCapability(pairing.pairingId(), "browser_media_control")).isTrue();
        assertThat(relayRegistry.hasCapability(pairing.pairingId(), "shell_exec")).isFalse();

        // 4. HEARTBEAT produces ACK
        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "HEARTBEAT",
                "pairingId", pairing.pairingId()
        )), true).get(5, TimeUnit.SECONDS);
        JsonNode hbAck = objectMapper.readTree(incoming.poll(5, TimeUnit.SECONDS));
        assertThat(hbAck.path("type").asText()).isEqualTo("ACK");
        assertThat(hbAck.path("messageType").asText()).isEqualTo("HEARTBEAT");

        // 5. Dispatched command correlates COMMAND -> COMMAND_ACK -> RESULT and blocks duplicate replay
        CompletableFuture<Map<String, Object>> rpcFuture = CompletableFuture.supplyAsync(() ->
                relayRegistry.sendCommand(
                        pairing.pairingId(),
                        "browser_media_control",
                        Map.of("action", "play", "query", "Kesariya"),
                        5000L
                ));

        JsonNode cmdFrame = objectMapper.readTree(incoming.poll(5, TimeUnit.SECONDS));
        assertThat(cmdFrame.path("type").asText()).isEqualTo("COMMAND");
        assertThat(cmdFrame.path("action").asText()).isEqualTo("browser_media_control");
        String callId = cmdFrame.path("callId").asText();
        assertThat(callId).isNotBlank();

        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "COMMAND_ACK",
                "callId", callId
        )), true).get(5, TimeUnit.SECONDS);

        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "RESULT",
                "callId", callId,
                "ok", true,
                "result", Map.of("playbackStarted", true, "url", "https://www.youtube.com/watch?v=BddP6PYo2gs")
        )), true).get(5, TimeUnit.SECONDS);

        Map<String, Object> cmdResult = rpcFuture.get(5, TimeUnit.SECONDS);
        assertThat(cmdResult).containsEntry("playbackStarted", true);

        // Replay of the same callId returns ERROR frame
        ws.sendText(objectMapper.writeValueAsString(Map.of(
                "type", "RESULT",
                "callId", callId,
                "ok", true,
                "result", Map.of("replay", true)
        )), true).get(5, TimeUnit.SECONDS);
        JsonNode replayErr = objectMapper.readTree(incoming.poll(5, TimeUnit.SECONDS));
        assertThat(replayErr.path("type").asText()).isEqualTo("ERROR");

        // 6. Unregistered / arbitrary capability is blocked server-side
        assertThatThrownBy(() -> relayRegistry.sendCommand(
                pairing.pairingId(),
                "shell_exec",
                Map.of("cmd", "whoami"),
                2000L
        )).isInstanceOf(IllegalArgumentException.class);

        // 7. Revoking pairing closes active WebSocket immediately and blocks reconnect
        pairingService.revokePairing(pairing.pairingId());
        Integer code = closeStatus.get(5, TimeUnit.SECONDS);
        assertThat(code).isNotNull();
        assertThat(relayRegistry.isOnline(pairing.pairingId())).isFalse();

        assertThatThrownBy(() -> client.newWebSocketBuilder()
                .header("x-tejas-pairing-id", pairing.pairingId())
                .header("x-tejas-agent-secret", pairing.pairingSecret())
                .buildAsync(wsUri, new WebSocket.Listener() {})
                .get(5, TimeUnit.SECONDS))
                .isNotNull();
    }
}
