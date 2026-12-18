package com.jarvis.integration.desktop.service;

import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.integration.desktop.model.DesktopAgentErrorCode;

/**
 * Structured desktop companion routing/execution exception preserving exact 6-state taxonomy
 * and command lifecycle verification metadata.
 */
public class DesktopAgentException extends AIProviderException {

    private final DesktopAgentErrorCode errorCode;
    private final String action;
    private final String callId;
    private final String deviceId;
    private final String deviceAlias;
    private final String agentMode;
    private final String executionStatus;
    private final boolean acknowledged;
    private final String verificationEvidence;

    public DesktopAgentException(
            DesktopAgentErrorCode errorCode,
            String message,
            String action,
            String callId,
            String deviceId,
            String deviceAlias,
            String agentMode,
            String executionStatus,
            boolean acknowledged,
            String verificationEvidence
    ) {
        super(message);
        this.errorCode = errorCode;
        this.action = action;
        this.callId = callId;
        this.deviceId = deviceId;
        this.deviceAlias = deviceAlias;
        this.agentMode = agentMode;
        this.executionStatus = executionStatus;
        this.acknowledged = acknowledged;
        this.verificationEvidence = verificationEvidence;
    }

    public DesktopAgentErrorCode getErrorCode() { return errorCode; }
    public String getAction() { return action; }
    public String getCallId() { return callId; }
    public String getDeviceId() { return deviceId; }
    public String getDeviceAlias() { return deviceAlias; }
    public String getAgentMode() { return agentMode; }
    public String getExecutionStatus() { return executionStatus; }
    public boolean isAcknowledged() { return acknowledged; }
    public String getVerificationEvidence() { return verificationEvidence; }
}
