package com.jarvis.integration.desktop.service;

import com.jarvis.agent.tool.ToolContext;
import java.util.List;
import java.util.Map;

/**
 * Unified desktop companion transport contract routing across authenticated remote WebSocket relays
 * (cloud/mobile) and loopback development bridges.
 */
public interface WindowsAgentClient {

    Map<String, Object> invoke(String action, Map<String, Object> params);

    default Map<String, Object> invoke(ToolContext context, String action, Map<String, Object> params) {
        return invoke(action, params);
    }

    boolean isReachable();

    default Map<String, Object> getDiagnosticStatus(ToolContext context) {
        boolean reachable = isReachable();
        return Map.of(
                "agentReachable", reachable,
                "paired", reachable,
                "statusCode", reachable ? "ONLINE" : "DESKTOP_AGENT_OFFLINE",
                "agentMode", "LOCAL_LOOPBACK",
                "registeredCapabilities", List.of(),
                "screenInspecting", isScreenInspecting(),
                "loopbackOnly", true
        );
    }

    default Map<String, Object> getDiagnosticStatus(ToolContext context, String requestedCapability) {
        return getDiagnosticStatus(context);
    }

    boolean isScreenInspecting();

    void setScreenInspecting(boolean active);
}
