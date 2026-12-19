package com.jarvis.integration.desktop.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.integration.desktop.model.DesktopAgentErrorCode;
import jakarta.websocket.CloseReason;
import jakarta.websocket.Session;
import java.io.IOException;
import java.time.Instant;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ExecutionException;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.TimeoutException;
import java.util.concurrent.atomic.AtomicBoolean;
import java.util.concurrent.atomic.AtomicReference;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

/**
 * In-memory registry of live outbound WebSocket relay connections from paired Windows companion agents,
 * enforcing allowlisted capabilities, heartbeat freshness, request correlation, and replay protection.
 */
@Component
public class AgentRelayRegistry {

    public static final Set<String> ALLOWED_CAPABILITIES = Set.of(
            "list_files",
            "find_files",
            "open_folder",
            "create_zip",
            "extract_zip",
            "delete_file",
            "discover_apps",
            "launch_app",
            "get_system_resources",
            "browser_open_search",
            "browser_open_url",
            "browser_search_site",
            "browser_media_control",
            "system_settings_action",
            "privileged_system_action",
            "send_app_prompt",
            "send_file_or_message",
            "inspect_open_browser_tab",
            "read_screen",
            "phone_launch_app",
            "phone_youtube_control",
            "phone_media_control",
            "phone_set_alarm",
            "phone_search_contacts",
            "phone_place_call",
            "phone_whatsapp_message",
            "phone_check_permissions",
            "phone_get_device_info"
    );

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final ObjectMapper objectMapper;
    private final long heartbeatTimeoutSeconds;
    private final Map<String, RelaySession> sessionsByPairingId = new ConcurrentHashMap<>();
    private final Map<String, PendingCommand> inFlightByCallId = new ConcurrentHashMap<>();
    private final Set<String> settledCallIds = ConcurrentHashMap.newKeySet();

    public AgentRelayRegistry(
            ObjectMapper objectMapper,
            @Value("${app.windows-agent.heartbeat-timeout-seconds:45}") long heartbeatTimeoutSeconds
    ) {
        this.objectMapper = objectMapper;
        this.heartbeatTimeoutSeconds = Math.max(10L, heartbeatTimeoutSeconds);
    }

    public List<String> registerSession(
            String pairingId,
            String deviceUid,
            Session wsSession,
            List<String> requestedCapabilities
    ) {
        Set<String> sanitized = new LinkedHashSet<>();
        if (requestedCapabilities != null) {
            for (String cap : requestedCapabilities) {
                if (cap != null && ALLOWED_CAPABILITIES.contains(cap.trim())) {
                    sanitized.add(cap.trim());
                }
            }
        }
        List<String> accepted = List.copyOf(sanitized);

        RelaySession previous = sessionsByPairingId.put(
                pairingId,
                new RelaySession(pairingId, deviceUid, wsSession, sanitized, Instant.now())
        );
        if (previous != null && previous.wsSession() != null && !previous.wsSession().getId().equals(wsSession.getId())) {
            closeQuietly(previous.wsSession(), CloseReason.CloseCodes.NORMAL_CLOSURE, "Superseded by newer connection");
        }
        return accepted;
    }

    public void updateHeartbeat(String pairingId) {
        RelaySession session = sessionsByPairingId.get(pairingId);
        if (session != null) {
            session.touchHeartbeat();
        }
    }

    public boolean isOnline(String pairingId) {
        RelaySession session = sessionsByPairingId.get(pairingId);
        if (session == null || session.wsSession() == null || !session.wsSession().isOpen()) {
            return false;
        }
        Instant cutoff = Instant.now().minusSeconds(heartbeatTimeoutSeconds);
        return !session.lastHeartbeatAt().isBefore(cutoff);
    }

    public boolean hasCapability(String pairingId, String capability) {
        RelaySession session = sessionsByPairingId.get(pairingId);
        return session != null && session.capabilities().contains(capability);
    }

    public Optional<RelaySession> findFirstOnlineSession() {
        return sessionsByPairingId.values().stream()
                .filter(s -> isOnline(s.pairingId()))
                .findFirst();
    }

    public Optional<RelaySession> getSession(String pairingId) {
        RelaySession session = sessionsByPairingId.get(pairingId);
        return (session != null && isOnline(pairingId)) ? Optional.of(session) : Optional.empty();
    }

    public void unregisterSession(String pairingId, Session wsSession) {
        if (pairingId == null) return;
        RelaySession existing = sessionsByPairingId.get(pairingId);
        if (existing != null && (wsSession == null || existing.wsSession().getId().equals(wsSession.getId()))) {
            sessionsByPairingId.remove(pairingId, existing);
            failInFlightForPairing(pairingId, "Windows companion agent disconnected.");
        }
    }

    public void closeSession(String pairingId, String reason) {
        RelaySession removed = sessionsByPairingId.remove(pairingId);
        if (removed != null) {
            closeQuietly(removed.wsSession(), CloseReason.CloseCodes.VIOLATED_POLICY, reason);
        }
        failInFlightForPairing(pairingId, reason != null ? reason : "Agent session closed.");
    }

    public void acknowledgeCommand(String pairingId, String callId) {
        if (callId == null || callId.isBlank()) return;
        PendingCommand pending = inFlightByCallId.get(callId);
        if (pending != null && pending.pairingId().equals(pairingId)) {
            pending.acknowledged().set(true);
            pending.acknowledgedAt().compareAndSet(null, Instant.now());
        }
    }

    public boolean completeCommandResult(String pairingId, String callId, boolean ok, Object resultObj, String error) {
        if (callId == null || callId.isBlank()) {
            return false;
        }
        // Replay protection: ignore already-settled or unknown callIds
        if (settledCallIds.contains(callId)) {
            return false;
        }
        PendingCommand pending = inFlightByCallId.get(callId);
        if (pending == null || !pending.pairingId().equals(pairingId)) {
            return false;
        }
        if (inFlightByCallId.remove(callId, pending)) {
            markSettled(callId);
            if (ok) {
                Map<String, Object> resultMap = (resultObj instanceof Map<?, ?>
                        || (resultObj instanceof JsonNode jn && jn.isObject()))
                        ? objectMapper.convertValue(resultObj, MAP_TYPE)
                        : Map.of();
                pending.future().complete(resultMap);
            } else {
                pending.future().completeExceptionally(
                        new DesktopAgentException(
                                DesktopAgentErrorCode.DESKTOP_ACTION_FAILED,
                                error != null && !error.isBlank() ? error : "Desktop agent execution failed.",
                                pending.action(),
                                callId,
                                pairingId,
                                pending.deviceAlias(),
                                "REMOTE_RELAY",
                                "FAILED",
                                pending.acknowledged().get(),
                                "Agent returned explicit execution error: " + (error != null ? error : "unknown")
                        )
                );
            }
            return true;
        }
        return false;
    }

    public Map<String, Object> sendCommand(
            String pairingId,
            String action,
            Map<String, Object> params,
            long timeoutMs
    ) {
        if (action == null || !ALLOWED_CAPABILITIES.contains(action)) {
            throw new IllegalArgumentException("Unregistered or forbidden desktop action: " + action);
        }
        return sendCommandWithOutcome(pairingId, null, action, params, timeoutMs).result();
    }

    public RelayDispatchOutcome sendCommandWithOutcome(
            String pairingId,
            String deviceAlias,
            String action,
            Map<String, Object> params,
            long timeoutMs
    ) {
        if (action == null || !ALLOWED_CAPABILITIES.contains(action)) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_TOOL_NOT_REGISTERED,
                    "Unregistered or disallowed desktop action: " + action,
                    action,
                    null,
                    pairingId,
                    deviceAlias,
                    "REMOTE_RELAY",
                    "REJECTED",
                    false,
                    "Action is not in the backend allowlisted capability set."
            );
        }
        RelaySession session = getSession(pairingId)
                .orElseThrow(() -> new DesktopAgentException(
                        DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE,
                        "Windows companion agent is offline for pairing: " + pairingId,
                        action,
                        null,
                        pairingId,
                        deviceAlias,
                        "REMOTE_RELAY",
                        "OFFLINE",
                        false,
                        "No live WebSocket relay session with valid heartbeat."
                ));
        if (!session.capabilities().contains(action)) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_TOOL_NOT_REGISTERED,
                    "Paired Windows agent does not register capability: " + action,
                    action,
                    null,
                    pairingId,
                    deviceAlias,
                    "REMOTE_RELAY",
                    "REJECTED",
                    false,
                    "Connected agent capabilities list does not include '" + action + "'."
            );
        }

        String callId = UUID.randomUUID().toString();
        CompletableFuture<Map<String, Object>> future = new CompletableFuture<>();
        PendingCommand pending = new PendingCommand(
                pairingId,
                deviceAlias,
                action,
                future,
                new AtomicBoolean(false),
                new AtomicReference<>(null)
        );
        inFlightByCallId.put(callId, pending);

        try {
            Instant issuedAt = Instant.now();
            Map<String, Object> envelope = new LinkedHashMap<>();
            envelope.put("type", "COMMAND");
            envelope.put("callId", callId);
            envelope.put("correlationId", callId);
            envelope.put("action", action);
            envelope.put("params", params != null ? params : Map.of());
            envelope.put("issuedAt", issuedAt.toString());
            envelope.put("createdAt", issuedAt.toString());
            envelope.put("expiresAt", issuedAt.plusMillis(Math.max(5000L, timeoutMs)).toString());
            sendText(session.wsSession(), objectMapper.writeValueAsString(envelope));

            Map<String, Object> result = future.get(Math.max(50L, timeoutMs), TimeUnit.MILLISECONDS);
            boolean acked = pending.acknowledged().get();
            Instant ackAt = pending.acknowledgedAt().get();
            String evidence = acked
                    ? "Command acknowledged by agent and verified RESULT payload received."
                    : "Verified RESULT payload received from connected Windows agent.";
            return new RelayDispatchOutcome(
                    callId,
                    pairingId,
                    session.deviceUid(),
                    deviceAlias,
                    action,
                    acked,
                    ackAt,
                    "VERIFIED",
                    evidence,
                    result != null ? result : Map.of()
            );
        } catch (TimeoutException ex) {
            boolean wasAcked = pending.acknowledged().get();
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_ACTION_FAILED,
                    wasAcked
                            ? "Windows companion acknowledged command '" + action + "' but did not deliver a verified execution result before timeout."
                            : "Windows companion command '" + action + "' timed out before receiving a result.",
                    action,
                    callId,
                    pairingId,
                    deviceAlias,
                    "REMOTE_RELAY",
                    wasAcked ? "ACKNOWLEDGED_WITHOUT_RESULT" : "TIMED_OUT",
                    wasAcked,
                    wasAcked
                            ? "Received COMMAND_ACK without subsequent verified RESULT."
                            : "Timed out waiting for agent RESULT."
            );
        } catch (ExecutionException ex) {
            if (ex.getCause() instanceof DesktopAgentException dae) {
                throw dae;
            }
            if (ex.getCause() instanceof AIProviderException ape) {
                throw ape;
            }
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_ACTION_FAILED,
                    ex.getCause() != null ? ex.getCause().getMessage() : "Desktop relay command failed.",
                    action,
                    callId,
                    pairingId,
                    deviceAlias,
                    "REMOTE_RELAY",
                    "FAILED",
                    pending.acknowledged().get(),
                    "Execution exception before completion."
            );
        } catch (DesktopAgentException ex) {
            throw ex;
        } catch (Exception ex) {
            if (ex instanceof InterruptedException) {
                Thread.currentThread().interrupt();
            }
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_ACTION_FAILED,
                    "Desktop relay command '" + action + "' failed: " + ex.getMessage(),
                    action,
                    callId,
                    pairingId,
                    deviceAlias,
                    "REMOTE_RELAY",
                    "FAILED",
                    pending.acknowledged().get(),
                    "Transport or serialization failure."
            );
        } finally {
            inFlightByCallId.remove(callId, pending);
            markSettled(callId);
        }
    }

    private void failInFlightForPairing(String pairingId, String message) {
        inFlightByCallId.forEach((callId, pending) -> {
            if (pending.pairingId().equals(pairingId) && inFlightByCallId.remove(callId, pending)) {
                markSettled(callId);
                boolean wasAcked = pending.acknowledged().get();
                pending.future().completeExceptionally(new DesktopAgentException(
                        DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE,
                        message,
                        pending.action(),
                        callId,
                        pairingId,
                        pending.deviceAlias(),
                        "REMOTE_RELAY",
                        wasAcked ? "ACKNOWLEDGED_WITHOUT_RESULT" : "DISCONNECTED",
                        wasAcked,
                        wasAcked
                                ? "Agent sent COMMAND_ACK but disconnected before returning a verified RESULT."
                                : "Agent WebSocket disconnected before command completion."
                ));
            }
        });
    }

    private void markSettled(String callId) {
        if (settledCallIds.size() > 2000) {
            settledCallIds.clear();
        }
        settledCallIds.add(callId);
    }

    private void sendText(Session session, String json) throws IOException {
        synchronized (session) {
            session.getBasicRemote().sendText(json);
        }
    }

    private void closeQuietly(Session session, CloseReason.CloseCode code, String reason) {
        if (session == null) return;
        try {
            if (session.isOpen()) {
                session.close(new CloseReason(code, reason != null ? reason : "Closed"));
            }
        } catch (Exception ignored) {
            // Ignore close race
        }
    }

    public static final class RelaySession {
        private final String pairingId;
        private final String deviceUid;
        private final Session wsSession;
        private final Set<String> capabilities;
        private final Instant connectedAt;
        private volatile Instant lastHeartbeatAt;

        RelaySession(
                String pairingId,
                String deviceUid,
                Session wsSession,
                Set<String> capabilities,
                Instant connectedAt
        ) {
            this.pairingId = pairingId;
            this.deviceUid = deviceUid;
            this.wsSession = wsSession;
            this.capabilities = Collections.unmodifiableSet(capabilities);
            this.connectedAt = connectedAt;
            this.lastHeartbeatAt = connectedAt;
        }

        public String pairingId() { return pairingId; }
        public String deviceUid() { return deviceUid; }
        public Session wsSession() { return wsSession; }
        public Set<String> capabilities() { return capabilities; }
        public Instant connectedAt() { return connectedAt; }
        public Instant lastHeartbeatAt() { return lastHeartbeatAt; }
        void touchHeartbeat() { this.lastHeartbeatAt = Instant.now(); }
    }

    private record PendingCommand(
            String pairingId,
            String deviceAlias,
            String action,
            CompletableFuture<Map<String, Object>> future,
            AtomicBoolean acknowledged,
            AtomicReference<Instant> acknowledgedAt
    ) {}

    public record RelayDispatchOutcome(
            String callId,
            String pairingId,
            String deviceUid,
            String deviceAlias,
            String action,
            boolean acknowledged,
            Instant acknowledgedAt,
            String executionStatus,
            String verificationEvidence,
            Map<String, Object> result
    ) {}
}
