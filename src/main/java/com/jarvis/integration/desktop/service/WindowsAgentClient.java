package com.jarvis.integration.desktop.service;

import java.util.Map;

/**
 * Authenticated local loopback bridge communicating with the Windows desktop companion agent.
 */
public interface WindowsAgentClient {

    Map<String, Object> invoke(String action, Map<String, Object> params);

    boolean isReachable();

    boolean isScreenInspecting();

    void setScreenInspecting(boolean active);
}
