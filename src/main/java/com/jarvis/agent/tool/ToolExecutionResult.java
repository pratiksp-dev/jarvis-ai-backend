package com.jarvis.agent.tool;

import java.util.Map;

/**
 * Structured outcome returned by an {@link AgentTool}, explicitly recording verification status.
 */
public record ToolExecutionResult(
        boolean success,
        boolean verified,
        String summary,
        Map<String, Object> data
) {
    public static ToolExecutionResult verifiedSuccess(String summary, Map<String, Object> data) {
        return new ToolExecutionResult(true, true, summary, data != null ? data : Map.of());
    }

    public static ToolExecutionResult failed(String summary) {
        return new ToolExecutionResult(false, false, summary, Map.of("error", summary));
    }
}
