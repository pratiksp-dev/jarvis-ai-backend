package com.jarvis.integration.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.ai.exception.AIProviderException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.net.http.WebSocket;
import java.time.Duration;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.CompletionStage;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * Strictly loopback-bound WebSocket client connecting to {@code windows-agent} over {@code 127.0.0.1}
 * for local development only.
 */
@Component("loopbackWindowsAgentClient")
public class WebSocketWindowsAgentClient {

    private static final Logger log = LoggerFactory.getLogger(WebSocketWindowsAgentClient.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final boolean enabled;
    private final URI wsUri;
    private final URI healthUri;
    private final String token;
    private final long timeoutMs;
    private final ObjectMapper objectMapper;
    private volatile HttpClient httpClient;
    private final AtomicBoolean screenInspecting = new AtomicBoolean(false);

    public WebSocketWindowsAgentClient(
            @Value("${app.windows-agent.enabled:true}") boolean enabled,
            @Value("${app.windows-agent.url:ws://127.0.0.1:8765}") String url,
            @Value("${app.windows-agent.token:}") String token,
            @Value("${app.windows-agent.timeout-ms:60000}") long timeoutMs,
            ObjectMapper objectMapper
    ) {
        this.enabled = enabled;
        this.wsUri = validateLoopbackUri(url);
        this.healthUri = URI.create("http://" + wsUri.getHost() + ":" + wsUri.getPort() + "/health");
        this.token = token != null ? token.trim() : "";
        this.timeoutMs = Math.max(2000L, timeoutMs);
        this.objectMapper = objectMapper;
    }

    private HttpClient client() {
        HttpClient current = httpClient;
        if (current == null) {
            synchronized (this) {
                current = httpClient;
                if (current == null) {
                    current = HttpClient.newBuilder()
                            .version(HttpClient.Version.HTTP_1_1)
                            .connectTimeout(Duration.ofMillis(5000))
                            .build();
                    httpClient = current;
                }
            }
        }
        return current;
    }

    public Map<String, Object> invoke(String action, Map<String, Object> params) {
        if (!enabled) {
            throw new AIProviderException("Windows desktop companion is disabled in configuration.");
        }
        if (token.isBlank()) {
            throw new AIProviderException("Paired TEJAS_AGENT_TOKEN is not configured.");
        }

        String callId = UUID.randomUUID().toString();
        CompletableFuture<String> replyFuture = new CompletableFuture<>();
        StringBuilder buffer = new StringBuilder();

        WebSocket ws = null;
        try {
            ws = client().newWebSocketBuilder()
                    .header("x-tejas-agent-token", token)
                    .connectTimeout(Duration.ofMillis(5000))
                    .buildAsync(wsUri, new WebSocket.Listener() {
                        @Override
                        public CompletionStage<?> onText(WebSocket webSocket, CharSequence data, boolean last) {
                            buffer.append(data);
                            if (last) {
                                replyFuture.complete(buffer.toString());
                            }
                            webSocket.request(1);
                            return null;
                        }

                        @Override
                        public void onError(WebSocket webSocket, Throwable error) {
                            replyFuture.completeExceptionally(error);
                        }
                    })
                    .get(5, TimeUnit.SECONDS);

            String requestJson = objectMapper.writeValueAsString(Map.of(
                    "id", callId,
                    "action", action,
                    "params", params != null ? params : Map.of()
            ));
            ws.sendText(requestJson, true).get(5, TimeUnit.SECONDS);

            String rawReply = replyFuture.get(timeoutMs, TimeUnit.MILLISECONDS);
            JsonNode root = objectMapper.readTree(rawReply);
            if (!root.path("ok").asBoolean(false)) {
                throw new AIProviderException(root.path("error").asText("Windows agent tool error"));
            }
            JsonNode resultNode = root.path("result");
            return resultNode.isObject()
                    ? objectMapper.convertValue(resultNode, MAP_TYPE)
                    : Map.of();
        } catch (AIProviderException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new AIProviderException("Windows companion agent unreachable on 127.0.0.1: " + ex.getMessage(), ex);
        } finally {
            if (ws != null) {
                try {
                    ws.sendClose(WebSocket.NORMAL_CLOSURE, "done");
                } catch (Exception ignored) {
                    // ignore close race
                }
            }
        }
    }

    public boolean isReachable() {
        if (!enabled) return false;
        try {
            HttpRequest req = HttpRequest.newBuilder(healthUri)
                    .version(HttpClient.Version.HTTP_1_1)
                    .timeout(Duration.ofMillis(2000))
                    .GET()
                    .build();
            HttpResponse<String> resp = client().send(req, HttpResponse.BodyHandlers.ofString());
            return resp.statusCode() == 200;
        } catch (Exception ex) {
            log.warn("Windows companion agent health probe failed for {}: {}", healthUri, ex.toString());
            return false;
        }
    }

    public boolean isEnabled() {
        return enabled;
    }

    public boolean hasConfiguredToken() {
        return token != null && !token.isBlank();
    }

    public boolean isScreenInspecting() {
        return screenInspecting.get();
    }

    public void setScreenInspecting(boolean active) {
        screenInspecting.set(active);
    }

    private URI validateLoopbackUri(String raw) {
        URI uri = URI.create(raw.trim());
        String host = uri.getHost() != null ? uri.getHost().toLowerCase(Locale.ROOT) : "";
        if (!"127.0.0.1".equals(host) && !"localhost".equals(host)) {
            throw new IllegalArgumentException(
                    "Windows companion agent must bind exclusively to 127.0.0.1 (got: " + host + ")"
            );
        }
        return uri;
    }
}
