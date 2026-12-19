package com.jarvis.integration.desktop.service;

import com.jarvis.agent.tool.ToolContext;
import com.jarvis.device.model.Device;
import com.jarvis.device.model.DeviceType;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.integration.desktop.model.AgentPairing;
import com.jarvis.integration.desktop.model.DesktopAgentErrorCode;
import com.jarvis.integration.desktop.repository.AgentPairingRepository;
import java.net.URI;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicBoolean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Service;

/**
 * Authoritative command router choosing between authenticated outbound remote WebSocket relays
 * (for deployed/remote operations) and explicit local loopback mode (for local development),
 * strictly enforcing paired device ownership, capability registration, and the 6-state error taxonomy.
 */
@Service
public class CompositeWindowsAgentClient implements WindowsAgentClient {

    private static final Set<String> ALLOWED_MEDIA_ACTIONS = Set.of(
            "play", "search", "pause", "toggle", "next", "fullscreen", "exit_fullscreen",
            "skip_ad", "auto_skip_ads", "stop_auto_skip"
    );
    private static final Set<String> ALLOWED_PHONE_MEDIA_ACTIONS = Set.of(
            "play", "pause", "resume", "toggle", "next", "previous",
            "volume_up", "volume_down", "mute", "unmute", "set_volume"
    );
    private static final Set<String> ALLOWED_PHONE_YOUTUBE_ACTIONS = Set.of(
            "open", "search", "play", "search_and_play"
    );
    private static final Set<String> ALLOWED_PHONE_ALARM_ACTIONS = Set.of(
            "set_alarm", "show_alarms"
    );
    private static final Set<String> ALLOWED_PHASES = Set.of("prepare", "execute");

    private final boolean enabled;
    private final boolean relayEnabled;
    private final boolean localLoopbackEnabled;
    private final long timeoutMs;
    private final WebSocketWindowsAgentClient loopbackClient;
    private final AgentRelayRegistry relayRegistry;
    private final AgentPairingRepository pairingRepository;
    private final DeviceRepository deviceRepository;
    private final AtomicBoolean remoteScreenInspecting = new AtomicBoolean(false);

    public CompositeWindowsAgentClient(
            @Value("${app.windows-agent.enabled:true}") boolean enabled,
            @Value("${app.windows-agent.relay-enabled:false}") boolean relayEnabled,
            @Value("${app.windows-agent.local-loopback-enabled:true}") boolean localLoopbackEnabled,
            @Value("${app.windows-agent.timeout-ms:60000}") long timeoutMs,
            WebSocketWindowsAgentClient loopbackClient,
            AgentRelayRegistry relayRegistry,
            AgentPairingRepository pairingRepository,
            DeviceRepository deviceRepository
    ) {
        this.enabled = enabled;
        this.relayEnabled = relayEnabled;
        this.localLoopbackEnabled = localLoopbackEnabled;
        this.timeoutMs = Math.max(1000L, timeoutMs);
        this.loopbackClient = loopbackClient;
        this.relayRegistry = relayRegistry;
        this.pairingRepository = pairingRepository;
        this.deviceRepository = deviceRepository;
    }

    @Override
    public Map<String, Object> invoke(String action, Map<String, Object> params) {
        return invoke(null, action, params);
    }

    @Override
    public Map<String, Object> invoke(ToolContext context, String action, Map<String, Object> params) {
        if (!enabled || (!relayEnabled && !localLoopbackEnabled)) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_COMPANION_DISABLED,
                    "Desktop companion is disabled in server configuration.",
                    action,
                    null,
                    null,
                    null,
                    "NONE",
                    "DISABLED",
                    false,
                    "app.windows-agent.enabled or transport flags are disabled."
            );
        }

        validateActionAndParameters(action, params);

        boolean isPhoneAction = action != null && action.startsWith("phone_");
        if (relayEnabled || isPhoneAction) {
            PairingResolution resolution = resolvePairingForContext(context, action);
            if (resolution.pairing() != null) {
                AgentPairing pairing = resolution.pairing();
                AgentRelayRegistry.RelayDispatchOutcome outcome = relayRegistry.sendCommandWithOutcome(
                        pairing.getPairingId(),
                        pairing.getDeviceLabel(),
                        action,
                        params,
                        timeoutMs
                );
                return buildVerifiedPayload(
                        action,
                        outcome.callId(),
                        pairing.getPairingId(),
                        pairing.getDeviceLabel(),
                        "REMOTE_RELAY",
                        outcome.acknowledged(),
                        outcome.executionStatus(),
                        outcome.verificationEvidence(),
                        outcome.result()
                );
            }

            // Never silently fall back to Windows loopback for mobile phone_* actions or when local loopback is disabled.
            if (isPhoneAction || !localLoopbackEnabled || resolution.errorCode() != DesktopAgentErrorCode.DESKTOP_AGENT_NOT_INSTALLED) {
                throw new DesktopAgentException(
                        resolution.errorCode(),
                        resolution.message(),
                        action,
                        null,
                        resolution.deviceId(),
                        resolution.deviceAlias(),
                        "REMOTE_RELAY",
                        "REJECTED",
                        false,
                        resolution.verificationEvidence()
                );
            }
        }

        // Local development loopback route (never used in cloud deployments where localLoopbackEnabled=false)
        if (!localLoopbackEnabled || !loopbackClient.isEnabled()) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_COMPANION_DISABLED,
                    "Local loopback companion mode is disabled.",
                    action,
                    null,
                    null,
                    null,
                    "LOCAL_LOOPBACK",
                    "DISABLED",
                    false,
                    "localLoopbackEnabled is false."
            );
        }
        if (!loopbackClient.hasConfiguredToken()) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED,
                    "Local Windows agent credential TEJAS_AGENT_TOKEN is not configured.",
                    action,
                    null,
                    "local-loopback",
                    "Local Workstation",
                    "LOCAL_LOOPBACK",
                    "UNPAIRED",
                    false,
                    "TEJAS_AGENT_TOKEN is blank."
            );
        }
        if (!loopbackClient.isReachable()) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE,
                    "Local Windows companion agent is offline on 127.0.0.1.",
                    action,
                    null,
                    "local-loopback",
                    "Local Workstation",
                    "LOCAL_LOOPBACK",
                    "OFFLINE",
                    false,
                    "Loopback /health probe failed."
            );
        }

        String localCallId = UUID.randomUUID().toString();
        try {
            Map<String, Object> rawResult = loopbackClient.invoke(action, params);
            return buildVerifiedPayload(
                    action,
                    localCallId,
                    "local-loopback",
                    "Local Workstation",
                    "LOCAL_LOOPBACK",
                    true,
                    "VERIFIED",
                    "Executed and verified over authenticated local loopback connection.",
                    rawResult
            );
        } catch (DesktopAgentException ex) {
            throw ex;
        } catch (Exception ex) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_ACTION_FAILED,
                    ex.getMessage() != null ? ex.getMessage() : "Local Windows agent execution failed.",
                    action,
                    localCallId,
                    "local-loopback",
                    "Local Workstation",
                    "LOCAL_LOOPBACK",
                    "FAILED",
                    true,
                    "Local agent returned an execution error."
            );
        }
    }

    @Override
    public boolean isReachable() {
        if (!enabled) return false;
        if (relayEnabled && relayRegistry.findFirstOnlineSession().isPresent()) {
            return true;
        }
        return localLoopbackEnabled && loopbackClient.isReachable();
    }

    @Override
    public Map<String, Object> getDiagnosticStatus(ToolContext context) {
        return getDiagnosticStatus(context, null);
    }

    @Override
    public Map<String, Object> getDiagnosticStatus(ToolContext context, String requestedCapability) {
        String cleanCapability = requestedCapability != null && !requestedCapability.isBlank()
                ? requestedCapability.trim()
                : null;
        if (!enabled || (!relayEnabled && !localLoopbackEnabled)) {
            return statusMap(false, false, DesktopAgentErrorCode.DESKTOP_COMPANION_DISABLED.name(), "NONE", null, List.of(), cleanCapability);
        }
        if (relayEnabled) {
            PairingResolution res = resolvePairingForContext(context, cleanCapability);
            if (res.pairing() != null) {
                AgentPairing pairing = res.pairing();
                Optional<AgentRelayRegistry.RelaySession> session = relayRegistry.getSession(pairing.getPairingId());
                if (session.isPresent()) {
                    List<String> caps = session.get().capabilities().stream().sorted().toList();
                    boolean capOk = cleanCapability == null
                            || (AgentRelayRegistry.ALLOWED_CAPABILITIES.contains(cleanCapability) && caps.contains(cleanCapability));
                    String statusCode = capOk ? "ONLINE" : DesktopAgentErrorCode.DESKTOP_TOOL_NOT_REGISTERED.name();
                    return statusMap(
                            true,
                            true,
                            statusCode,
                            "REMOTE_RELAY",
                            pairing.getDeviceLabel(),
                            caps,
                            cleanCapability
                    );
                }
                return statusMap(
                        false,
                        true,
                        DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE.name(),
                        "REMOTE_RELAY",
                        pairing.getDeviceLabel(),
                        List.of(),
                        cleanCapability
                );
            }
            if (!localLoopbackEnabled || res.errorCode() != DesktopAgentErrorCode.DESKTOP_AGENT_NOT_INSTALLED) {
                return statusMap(
                        false,
                        false,
                        res.errorCode().name(),
                        "REMOTE_RELAY",
                        res.deviceAlias(),
                        List.of(),
                        cleanCapability
                );
            }
        }
        boolean localUp = localLoopbackEnabled && loopbackClient.isReachable();
        if (!localLoopbackEnabled) {
            return statusMap(false, false, DesktopAgentErrorCode.DESKTOP_COMPANION_DISABLED.name(), "NONE", null, List.of(), cleanCapability);
        }
        if (!loopbackClient.hasConfiguredToken()) {
            return statusMap(false, false, DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED.name(), "LOCAL_LOOPBACK", "Local Workstation", List.of(), cleanCapability);
        }
        List<String> localCaps = localUp
                ? AgentRelayRegistry.ALLOWED_CAPABILITIES.stream().sorted().toList()
                : List.of();
        boolean capOk = !localUp || cleanCapability == null || localCaps.contains(cleanCapability);
        String localStatus = !localUp
                ? DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE.name()
                : (capOk ? "ONLINE" : DesktopAgentErrorCode.DESKTOP_TOOL_NOT_REGISTERED.name());
        return statusMap(
                localUp,
                true,
                localStatus,
                "LOCAL_LOOPBACK",
                "Local Workstation",
                localCaps,
                cleanCapability
        );
    }

    @Override
    public boolean isScreenInspecting() {
        return remoteScreenInspecting.get() || loopbackClient.isScreenInspecting();
    }

    @Override
    public void setScreenInspecting(boolean active) {
        remoteScreenInspecting.set(active);
        loopbackClient.setScreenInspecting(active);
    }

    private void validateActionAndParameters(String action, Map<String, Object> params) {
        if (action == null || action.isBlank() || !AgentRelayRegistry.ALLOWED_CAPABILITIES.contains(action.trim())) {
            throw new DesktopAgentException(
                    DesktopAgentErrorCode.DESKTOP_TOOL_NOT_REGISTERED,
                    "Requested desktop capability '" + action + "' is not registered or is blocked by security policy.",
                    action,
                    null,
                    null,
                    null,
                    "NONE",
                    "REJECTED",
                    false,
                    "Action rejected by backend capability allowlist."
            );
        }
        Map<String, Object> safeParams = params != null ? params : Map.of();
        if ("browser_open_url".equals(action)) {
            String url = safeParams.get("url") != null ? String.valueOf(safeParams.get("url")).trim() : "";
            if (!isSafeHttpUrl(url)) {
                throw invalidParamsException(action, "browser_open_url requires a valid http/https URL.");
            }
        } else if ("browser_media_control".equals(action)) {
            String mediaAction = safeParams.get("action") != null
                    ? String.valueOf(safeParams.get("action")).trim().toLowerCase(Locale.ROOT)
                    : "play";
            if (!ALLOWED_MEDIA_ACTIONS.contains(mediaAction)) {
                throw invalidParamsException(action, "Unsupported media control action: " + mediaAction);
            }
        } else if ("launch_app".equals(action)) {
            String appName = safeParams.get("appName") != null ? String.valueOf(safeParams.get("appName")).trim() : "";
            if (appName.isBlank()) {
                throw invalidParamsException(action, "launch_app requires a non-empty appName.");
            }
        } else if ("delete_file".equals(action)) {
            String targetPath = safeParams.get("targetPath") != null ? String.valueOf(safeParams.get("targetPath")).trim() : "";
            if (targetPath.isBlank()) {
                throw invalidParamsException(action, "delete_file requires targetPath.");
            }
        } else if ("send_app_prompt".equals(action)) {
            String appName = safeParams.get("appName") != null ? String.valueOf(safeParams.get("appName")).trim() : "";
            String prompt = safeParams.get("prompt") != null ? String.valueOf(safeParams.get("prompt")).trim() : "";
            if (appName.isBlank() || prompt.isBlank()) {
                throw invalidParamsException(action, "send_app_prompt requires non-empty appName and prompt.");
            }
        } else if ("phone_launch_app".equals(action)) {
            String appName = strParam(safeParams, "appName");
            String packageName = strParam(safeParams, "packageName");
            if (appName.isBlank() && packageName.isBlank()) {
                throw invalidParamsException(action, "phone_launch_app requires non-empty appName or packageName.");
            }
        } else if ("phone_youtube_control".equals(action)) {
            String ytAction = strParam(safeParams, "action").toLowerCase(Locale.ROOT);
            if (ytAction.isBlank()) {
                ytAction = "open";
            }
            if (!ALLOWED_PHONE_YOUTUBE_ACTIONS.contains(ytAction)) {
                throw invalidParamsException(action, "Unsupported phone_youtube_control action: " + ytAction);
            }
            if (!"open".equals(ytAction) && strParam(safeParams, "query").isBlank() && strParam(safeParams, "videoId").isBlank()) {
                throw invalidParamsException(action, "phone_youtube_control requires non-empty query or videoId for " + ytAction + ".");
            }
        } else if ("phone_media_control".equals(action)) {
            String mediaAction = strParam(safeParams, "action").toLowerCase(Locale.ROOT);
            if (!ALLOWED_PHONE_MEDIA_ACTIONS.contains(mediaAction)) {
                throw invalidParamsException(action, "Unsupported phone_media_control action: " + mediaAction);
            }
            if ("set_volume".equals(mediaAction) && safeParams.get("level") != null) {
                int level = parseIntParam(safeParams.get("level"), -1);
                if (level < 0 || level > 100) {
                    throw invalidParamsException(action, "phone_media_control set_volume level must be between 0 and 100.");
                }
            }
        } else if ("phone_set_alarm".equals(action)) {
            String alarmAction = strParam(safeParams, "action").toLowerCase(Locale.ROOT);
            if (alarmAction.isBlank()) {
                alarmAction = "set_alarm";
            }
            if (!ALLOWED_PHONE_ALARM_ACTIONS.contains(alarmAction)) {
                throw invalidParamsException(action, "Unsupported phone_set_alarm action: " + alarmAction);
            }
            if ("set_alarm".equals(alarmAction)) {
                if (safeParams.get("hour") != null) {
                    int hour = parseIntParam(safeParams.get("hour"), -1);
                    if (hour < 0 || hour > 23) {
                        throw invalidParamsException(action, "phone_set_alarm hour must be between 0 and 23.");
                    }
                }
                if (safeParams.get("minute") != null) {
                    int minute = parseIntParam(safeParams.get("minute"), -1);
                    if (minute < 0 || minute > 59) {
                        throw invalidParamsException(action, "phone_set_alarm minute must be between 0 and 59.");
                    }
                }
            }
        } else if ("phone_search_contacts".equals(action)) {
            if (strParam(safeParams, "query").isBlank()) {
                throw invalidParamsException(action, "phone_search_contacts requires a non-empty query.");
            }
        } else if ("phone_place_call".equals(action)) {
            String phase = strParam(safeParams, "phase").toLowerCase(Locale.ROOT);
            if (!phase.isBlank() && !ALLOWED_PHASES.contains(phase)) {
                throw invalidParamsException(action, "phone_place_call phase must be prepare or execute.");
            }
            if (strParam(safeParams, "phoneNumber").isBlank() && strParam(safeParams, "contactName").isBlank()) {
                throw invalidParamsException(action, "phone_place_call requires phoneNumber or contactName.");
            }
        } else if ("phone_whatsapp_message".equals(action)) {
            String phase = strParam(safeParams, "phase").toLowerCase(Locale.ROOT);
            if (!phase.isBlank() && !ALLOWED_PHASES.contains(phase)) {
                throw invalidParamsException(action, "phone_whatsapp_message phase must be prepare or execute.");
            }
            if (strParam(safeParams, "recipient").isBlank() && strParam(safeParams, "phoneNumber").isBlank()) {
                throw invalidParamsException(action, "phone_whatsapp_message requires recipient or phoneNumber.");
            }
            if (strParam(safeParams, "message").isBlank()) {
                throw invalidParamsException(action, "phone_whatsapp_message requires a non-empty message.");
            }
        }
    }

    private String strParam(Map<String, Object> params, String key) {
        Object val = params.get(key);
        return val != null ? String.valueOf(val).trim() : "";
    }

    private int parseIntParam(Object val, int fallback) {
        if (val instanceof Number n) {
            return n.intValue();
        }
        try {
            return Integer.parseInt(String.valueOf(val).trim());
        } catch (Exception ex) {
            return fallback;
        }
    }

    private DesktopAgentException invalidParamsException(String action, String msg) {
        return new DesktopAgentException(
                DesktopAgentErrorCode.DESKTOP_ACTION_FAILED,
                msg,
                action,
                null,
                null,
                null,
                "NONE",
                "REJECTED",
                false,
                "Backend parameter validation rejected malformed arguments."
        );
    }

    private boolean isSafeHttpUrl(String url) {
        try {
            URI uri = URI.create(url);
            String scheme = uri.getScheme() != null ? uri.getScheme().toLowerCase(Locale.ROOT) : "";
            return ("http".equals(scheme) || "https".equals(scheme)) && uri.getHost() != null && !uri.getHost().isBlank();
        } catch (Exception ex) {
            return false;
        }
    }

    private PairingResolution resolvePairingForContext(ToolContext context, String action) {
        final boolean phoneAction = action != null && action.startsWith("phone_");
        String callerUid = (context != null && context.deviceUid() != null && !context.deviceUid().isBlank())
                ? context.deviceUid().trim().toLowerCase(Locale.ROOT)
                : "";
        String callerOwnerKey = (context != null && context.ownerKey() != null && !context.ownerKey().isBlank())
                ? context.ownerKey().trim()
                : "local-owner";

        if (!callerUid.isBlank()) {
            List<AgentPairing> devicePairings = pairingRepository.findByDeviceDeviceUidOrderByCreatedAtDesc(callerUid);
            if (!devicePairings.isEmpty()) {
                List<AgentPairing> ownerMatched = devicePairings.stream()
                        .filter(p -> callerOwnerKey.equals(p.getOwnerKey()))
                        .toList();
                if (ownerMatched.isEmpty()) {
                    return PairingResolution.error(
                            DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED,
                            "Paired Windows device does not belong to the authenticated operator.",
                            callerUid,
                            null,
                            "Owner mismatch on requested device pairing."
                    );
                }
                List<AgentPairing> activeList = ownerMatched.stream()
                        .filter(p -> !p.isRevoked())
                        .toList();
                if (activeList.isEmpty()) {
                    return PairingResolution.error(
                            DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED,
                            "Windows companion pairing has been revoked. Re-pair this device to continue.",
                            ownerMatched.get(0).getPairingId(),
                            ownerMatched.get(0).getDeviceLabel(),
                            "Device pairing exists only in REVOKED state."
                    );
                }
                boolean hasMatchingPlatform = activeList.stream()
                        .anyMatch(p -> phoneAction ? isAndroidPairing(p) : !isAndroidPairing(p));
                if (hasMatchingPlatform) {
                    return PairingResolution.paired(selectPreferredPairing(activeList, phoneAction));
                }
            }
        }

        // Select from paired devices belonging to callerOwnerKey, routing phone_* actions to
        // Android companions and desktop actions to Windows companions independently.
        List<AgentPairing> ownerPairings = pairingRepository.findByOwnerKeyOrderByCreatedAtDesc(callerOwnerKey);
        if (ownerPairings.isEmpty()) {
            List<AgentPairing> allAnyOwner = pairingRepository.findAllByOrderByCreatedAtDesc();
            if (!allAnyOwner.isEmpty()) {
                return PairingResolution.error(
                        DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED,
                        "No paired Windows companion belongs to this operator.",
                        callerUid.isBlank() ? null : callerUid,
                        null,
                        "Cross-operator isolation prevented routing to another operator's paired agent."
                );
            }
            return PairingResolution.error(
                    DesktopAgentErrorCode.DESKTOP_AGENT_NOT_INSTALLED,
                    "No Windows companion agent has been installed or paired yet.",
                    callerUid.isBlank() ? null : callerUid,
                    null,
                    "No agent pairings registered."
            );
        }

        List<AgentPairing> activeOwnerPairings = ownerPairings.stream()
                .filter(p -> !p.isRevoked())
                .toList();
        if (activeOwnerPairings.isEmpty()) {
            return PairingResolution.error(
                    DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED,
                    "Windows companion pairing was revoked or unpaired.",
                    ownerPairings.get(0).getPairingId(),
                    ownerPairings.get(0).getDeviceLabel(),
                    "All operator pairings are currently revoked."
            );
        }

        return PairingResolution.paired(selectPreferredPairing(activeOwnerPairings, phoneAction));
    }

    private boolean isAndroidPairing(AgentPairing pairing) {
        if (pairing == null || pairing.getDevice() == null || pairing.getDevice().getDeviceType() == null) {
            return false;
        }
        DeviceType type = pairing.getDevice().getDeviceType();
        return type == DeviceType.ANDROID_MOBILE_COMPANION
                || type == DeviceType.ANDROID_MOBILE_PWA
                || type == DeviceType.ANDROID_TABLET_PWA;
    }

    private AgentPairing selectPreferredPairing(List<AgentPairing> activeList, boolean phoneAction) {
        List<AgentPairing> platformMatches = activeList.stream()
                .filter(p -> phoneAction ? isAndroidPairing(p) : !isAndroidPairing(p))
                .toList();
        List<AgentPairing> candidates = platformMatches.isEmpty() ? activeList : platformMatches;
        return candidates.stream()
                .filter(p -> relayRegistry.isOnline(p.getPairingId()))
                .findFirst()
                .orElse(candidates.get(0));
    }

    private Map<String, Object> buildVerifiedPayload(
            String action,
            String callId,
            String deviceId,
            String deviceAlias,
            String agentMode,
            boolean acknowledged,
            String executionStatus,
            String verificationEvidence,
            Map<String, Object> rawResult
    ) {
        Map<String, Object> resultCopy = rawResult != null ? new LinkedHashMap<>(rawResult) : new LinkedHashMap<>();
        Map<String, Object> payload = new LinkedHashMap<>(resultCopy);
        payload.put("statusCode", "VERIFIED");
        payload.put("action", action);
        payload.put("callId", callId);
        payload.put("deviceId", deviceId);
        payload.put("deviceAlias", deviceAlias);
        payload.put("agentMode", agentMode);
        payload.put("executionStatus", executionStatus);
        payload.put("acknowledged", acknowledged);
        payload.put("executed", true);
        payload.put("verified", true);
        payload.put("result", resultCopy);
        payload.put("error", null);
        payload.put("verificationEvidence", verificationEvidence);
        return payload;
    }

    private Map<String, Object> statusMap(
            boolean reachable,
            boolean paired,
            String statusCode,
            String agentMode,
            String deviceAlias,
            List<String> registeredCapabilities,
            String requestedCapability
    ) {
        List<String> caps = registeredCapabilities != null ? registeredCapabilities : List.of();
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("agentReachable", reachable);
        map.put("paired", paired);
        map.put("statusCode", statusCode);
        map.put("agentMode", agentMode);
        map.put("deviceAlias", deviceAlias);
        map.put("registeredCapabilities", caps);
        if (requestedCapability != null) {
            map.put("requestedCapability", requestedCapability);
            map.put("capabilityAvailable", reachable
                    && AgentRelayRegistry.ALLOWED_CAPABILITIES.contains(requestedCapability)
                    && caps.contains(requestedCapability));
        }
        map.put("recoveryGuidance", recoveryGuidanceFor(statusCode, requestedCapability));
        map.put("screenInspecting", isScreenInspecting());
        map.put("loopbackOnly", "LOCAL_LOOPBACK".equals(agentMode));
        return map;
    }

    private String recoveryGuidanceFor(String statusCode, String requestedCapability) {
        if ("ONLINE".equals(statusCode)) {
            return "Windows companion is paired, online, and ready.";
        }
        if (DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE.name().equals(statusCode)) {
            return "Windows PC is paired but offline. Start the Tejas Windows agent on your PC and check outbound network/WebSocket connectivity.";
        }
        if (DesktopAgentErrorCode.DESKTOP_AGENT_NOT_PAIRED.name().equals(statusCode)) {
            return "Create a pairing credential below (or via Settings) and pair your Windows agent before running desktop actions.";
        }
        if (DesktopAgentErrorCode.DESKTOP_AGENT_NOT_INSTALLED.name().equals(statusCode)) {
            return "No Windows companion agent has been paired yet. Install and pair the Windows agent on your PC.";
        }
        if (DesktopAgentErrorCode.DESKTOP_TOOL_NOT_REGISTERED.name().equals(statusCode)) {
            return "Connected agent does not advertise capability '"
                    + (requestedCapability != null ? requestedCapability : "requested tool")
                    + "'. Restart or update your Windows agent configuration.";
        }
        return "Desktop companion routing is disabled in backend configuration.";
    }

    private record PairingResolution(
            AgentPairing pairing,
            DesktopAgentErrorCode errorCode,
            String message,
            String deviceId,
            String deviceAlias,
            String verificationEvidence
    ) {
        static PairingResolution paired(AgentPairing pairing) {
            return new PairingResolution(pairing, null, null, pairing.getPairingId(), pairing.getDeviceLabel(), null);
        }

        static PairingResolution error(
                DesktopAgentErrorCode code,
                String message,
                String deviceId,
                String deviceAlias,
                String evidence
        ) {
            return new PairingResolution(null, code, message, deviceId, deviceAlias, evidence);
        }
    }
}
