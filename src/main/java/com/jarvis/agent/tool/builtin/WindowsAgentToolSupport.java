package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.model.DesktopAgentErrorCode;
import com.jarvis.integration.desktop.service.DesktopAgentException;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.function.Function;

/**
 * Shared execution helper for Windows companion agent tools preserving the 6-state error taxonomy
 * and structured execution lifecycle verification fields.
 */
final class WindowsAgentToolSupport {

    private WindowsAgentToolSupport() {
    }

    static String stringArg(Map<String, Object> arguments, String key) {
        if (arguments == null || arguments.get(key) == null) {
            return "";
        }
        return String.valueOf(arguments.get(key)).trim();
    }

    static ToolExecutionResult invokeAgent(
            WindowsAgentClient agentClient,
            String action,
            Map<String, Object> params,
            Function<Map<String, Object>, String> summaryBuilder
    ) {
        return invokeAgent(agentClient, null, action, params, summaryBuilder);
    }

    static ToolExecutionResult invokeAgent(
            WindowsAgentClient agentClient,
            ToolContext context,
            String action,
            Map<String, Object> params,
            Function<Map<String, Object>, String> summaryBuilder
    ) {
        try {
            Map<String, Object> result = agentClient.invoke(context, action, params);
            String summary = summaryBuilder.apply(result);
            return ToolExecutionResult.verifiedSuccess(summary, result);
        } catch (DesktopAgentException ex) {
            return structuredFailure(ex);
        } catch (IllegalStateException ex) {
            String summary = "DESKTOP_AGENT_OFFLINE: Windows desktop companion agent is offline. " + ex.getMessage();
            Map<String, Object> data = failurePayload(
                    DesktopAgentErrorCode.DESKTOP_AGENT_OFFLINE.name(),
                    action,
                    null,
                    null,
                    null,
                    "NONE",
                    "OFFLINE",
                    false,
                    summary,
                    ex.getMessage()
            );
            return new ToolExecutionResult(false, false, summary, data);
        } catch (Exception ex) {
            String summary = "DESKTOP_ACTION_FAILED: Windows agent action '" + action + "' failed: " + ex.getMessage();
            Map<String, Object> data = failurePayload(
                    DesktopAgentErrorCode.DESKTOP_ACTION_FAILED.name(),
                    action,
                    null,
                    null,
                    null,
                    "NONE",
                    "FAILED",
                    false,
                    summary,
                    ex.getMessage()
            );
            return new ToolExecutionResult(false, false, summary, data);
        }
    }

    static ToolExecutionResult structuredFailure(DesktopAgentException ex) {
        String code = ex.getErrorCode() != null
                ? ex.getErrorCode().name()
                : DesktopAgentErrorCode.DESKTOP_ACTION_FAILED.name();
        String summary = code + ": " + ex.getMessage();
        Map<String, Object> data = failurePayload(
                code,
                ex.getAction(),
                ex.getCallId(),
                ex.getDeviceId(),
                ex.getDeviceAlias(),
                ex.getAgentMode(),
                ex.getExecutionStatus(),
                ex.isAcknowledged(),
                ex.getMessage(),
                ex.getVerificationEvidence()
        );
        return new ToolExecutionResult(false, false, summary, data);
    }

    private static Map<String, Object> failurePayload(
            String statusCode,
            String action,
            String callId,
            String deviceId,
            String deviceAlias,
            String agentMode,
            String executionStatus,
            boolean acknowledged,
            String error,
            String verificationEvidence
    ) {
        Map<String, Object> data = new LinkedHashMap<>();
        data.put("statusCode", statusCode);
        data.put("action", action);
        data.put("callId", callId);
        data.put("deviceId", deviceId);
        data.put("deviceAlias", deviceAlias);
        data.put("agentMode", agentMode);
        data.put("executionStatus", executionStatus);
        data.put("acknowledged", acknowledged);
        data.put("executed", false);
        data.put("verified", false);
        data.put("result", null);
        data.put("error", error);
        data.put("verificationEvidence", verificationEvidence);
        return data;
    }
}
