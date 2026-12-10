package com.jarvis.agent.model;

/**
 * Risk classification governing whether a tool may execute automatically or requires user confirmation.
 */
public enum ToolRiskLevel {
    LOW_REVERSIBLE,
    EXTERNAL_COMMUNICATION,
    SENSITIVE_PRIVILEGED;

    public boolean requiresApproval() {
        return this != LOW_REVERSIBLE;
    }
}
