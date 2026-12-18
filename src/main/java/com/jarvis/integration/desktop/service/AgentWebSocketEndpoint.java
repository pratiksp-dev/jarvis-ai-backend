package com.jarvis.integration.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.websocket.CloseReason;
import jakarta.websocket.Endpoint;
import jakarta.websocket.EndpointConfig;
import jakarta.websocket.MessageHandler;
import jakarta.websocket.Session;
import java.io.IOException;
import java.time.Instant;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Component;

/**
 * Authenticated backend WebSocket relay endpoint ({@code /ws/agent}) accepting outbound connections
 * from paired Windows companion agents. Rejects unauthenticated or revoked pairings immediately.
 */
@Component
public class AgentWebSocketEndpoint extends Endpoint {

    public static final String PROP_AUTHORIZED = "tejas.agent.authorized";
    public static final String PROP_PAIRING_ID = "tejas.agent.pairingId";
    public static final String PROP_DEVICE_UID = "tejas.agent.deviceUid";

    private static final Logger log = LoggerFactory.getLogger(AgentWebSocketEndpoint.class);
    private static final TypeReference<List<String>> STRING_LIST_TYPE = new TypeReference<>() {};

    private final AgentPairingService pairingService;
    private final AgentRelayRegistry relayRegistry;
    private final ObjectMapper objectMapper;

    public AgentWebSocketEndpoint(
            AgentPairingService pairingService,
            AgentRelayRegistry relayRegistry,
            ObjectMapper objectMapper
    ) {
        this.pairingService = pairingService;
        this.relayRegistry = relayRegistry;
        this.objectMapper = objectMapper;
    }

    @Override
    public void onOpen(Session session, EndpointConfig config) {
        Map<String, Object> props = session.getUserProperties();
        boolean authorized = Boolean.TRUE.equals(props.get(PROP_AUTHORIZED));
        String pairingId = props.get(PROP_PAIRING_ID) instanceof String s ? s : null;
        String deviceUid = props.get(PROP_DEVICE_UID) instanceof String s ? s : null;

        if (!authorized || pairingId == null || pairingId.isBlank()) {
            closeWithPolicy(session, "Unauthorized or revoked agent pairing.");
            return;
        }

        session.setMaxIdleTimeout(90_000L);
        session.addMessageHandler(String.class, (MessageHandler.Whole<String>) raw ->
                handleIncomingMessage(session, pairingId, deviceUid, raw));
    }

    @Override
    public void onClose(Session session, CloseReason closeReason) {
        String pairingId = session.getUserProperties().get(PROP_PAIRING_ID) instanceof String s ? s : null;
        if (pairingId != null) {
            relayRegistry.unregisterSession(pairingId, session);
            if (!relayRegistry.isOnline(pairingId)) {
                pairingService.markOffline(pairingId);
            }
        }
    }

    @Override
    public void onError(Session session, Throwable thr) {
        String pairingId = session.getUserProperties().get(PROP_PAIRING_ID) instanceof String s ? s : null;
        log.warn("Agent WebSocket error for pairing {}: {}", pairingId, thr != null ? thr.getMessage() : "unknown");
        if (pairingId != null) {
            relayRegistry.unregisterSession(pairingId, session);
            if (!relayRegistry.isOnline(pairingId)) {
                pairingService.markOffline(pairingId);
            }
        }
    }

    private void handleIncomingMessage(Session session, String pairingId, String deviceUid, String raw) {
        JsonNode root;
        try {
            root = objectMapper.readTree(raw);
        } catch (Exception ex) {
            sendError(session, null, "Malformed JSON frame.");
            return;
        }

        String type = root.path("type").asText("").trim().toUpperCase();
        switch (type) {
            case "REGISTER" -> handleRegister(session, pairingId, deviceUid, root);
            case "HEARTBEAT" -> handleHeartbeat(session, pairingId);
            case "COMMAND_ACK" -> relayRegistry.acknowledgeCommand(pairingId, root.path("callId").asText(""));
            case "RESULT" -> handleCommandResult(session, pairingId, root);
            default -> sendError(session, root.path("callId").asText(null), "Unsupported relay message type: " + type);
        }
    }

    private void handleRegister(Session session, String pairingId, String deviceUid, JsonNode root) {
        String claimedPairing = root.path("pairingId").asText("").trim();
        if (!claimedPairing.isBlank() && !claimedPairing.equals(pairingId)) {
            closeWithPolicy(session, "Mismatched pairing identity.");
            return;
        }
        String claimedUid = root.path("deviceUid").asText("").trim();
        if (!claimedUid.isBlank() && deviceUid != null && !claimedUid.equalsIgnoreCase(deviceUid)) {
            closeWithPolicy(session, "Mismatched device identity.");
            return;
        }

        List<String> requestedCapabilities = List.of();
        if (root.path("capabilities").isArray()) {
            requestedCapabilities = objectMapper.convertValue(root.path("capabilities"), STRING_LIST_TYPE);
        }

        List<String> accepted = relayRegistry.registerSession(pairingId, deviceUid, session, requestedCapabilities);
        pairingService.markOnline(pairingId, accepted);

        sendJson(session, Map.of(
                "type", "ACK",
                "messageType", "REGISTER",
                "pairingId", pairingId,
                "acceptedCapabilities", accepted,
                "timestamp", Instant.now().toString()
        ));
    }

    private void handleHeartbeat(Session session, String pairingId) {
        if (!relayRegistry.getSession(pairingId).isPresent()) {
            // Require explicit REGISTER before HEARTBEAT
            sendError(session, null, "Agent must send REGISTER before HEARTBEAT.");
            return;
        }
        relayRegistry.updateHeartbeat(pairingId);
        pairingService.markHeartbeat(pairingId);
        sendJson(session, Map.of(
                "type", "ACK",
                "messageType", "HEARTBEAT",
                "pairingId", pairingId,
                "timestamp", Instant.now().toString()
        ));
    }

    private void handleCommandResult(Session session, String pairingId, JsonNode root) {
        String callId = root.path("callId").asText("").trim();
        boolean ok = root.path("ok").asBoolean(false);
        Object resultObj = root.has("result") ? root.get("result") : Map.of();
        String error = root.path("error").asText("");
        boolean accepted = relayRegistry.completeCommandResult(pairingId, callId, ok, resultObj, error);
        if (!accepted) {
            sendError(session, callId, "Rejected unknown, duplicate, or expired command result.");
        }
    }

    private void sendError(Session session, String callId, String error) {
        sendJson(session, Map.of(
                "type", "ERROR",
                "callId", callId == null ? "" : callId,
                "error", error,
                "timestamp", Instant.now().toString()
        ));
    }

    private void sendJson(Session session, Object payload) {
        if (session == null || !session.isOpen()) return;
        try {
            synchronized (session) {
                session.getBasicRemote().sendText(objectMapper.writeValueAsString(payload));
            }
        } catch (IOException ex) {
            log.warn("Failed sending WebSocket frame to agent: {}", ex.getMessage());
        }
    }

    private void closeWithPolicy(Session session, String reason) {
        try {
            if (session != null && session.isOpen()) {
                session.close(new CloseReason(CloseReason.CloseCodes.VIOLATED_POLICY, reason));
            }
        } catch (IOException ignored) {
            // Ignore close failure
        }
    }
}
