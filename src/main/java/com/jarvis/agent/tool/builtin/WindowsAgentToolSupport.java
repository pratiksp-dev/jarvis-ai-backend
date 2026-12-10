package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.Map;
import java.util.function.Function;

/**
 * Shared execution helper for Windows companion agent tools.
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
        try {
            Map<String, Object> result = agentClient.invoke(action, params);
            String summary = summaryBuilder.apply(result);
            return ToolExecutionResult.verifiedSuccess(summary, result);
        } catch (IllegalStateException ex) {
            return ToolExecutionResult.failed(
                    "Windows desktop companion agent is not connected on 127.0.0.1. Start windows-agent to enable this action. Details: "
                            + ex.getMessage()
            );
        } catch (Exception ex) {
            return ToolExecutionResult.failed("Windows agent action '" + action + "' failed: " + ex.getMessage());
        }
    }
}
