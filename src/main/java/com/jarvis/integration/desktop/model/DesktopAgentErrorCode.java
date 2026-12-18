package com.jarvis.integration.desktop.model;

/**
 * Six-state capability and execution failure taxonomy for Windows desktop companion routing.
 */
public enum DesktopAgentErrorCode {
    DESKTOP_COMPANION_DISABLED,
    DESKTOP_AGENT_NOT_INSTALLED,
    DESKTOP_AGENT_NOT_PAIRED,
    DESKTOP_AGENT_OFFLINE,
    DESKTOP_TOOL_NOT_REGISTERED,
    DESKTOP_ACTION_FAILED
}
