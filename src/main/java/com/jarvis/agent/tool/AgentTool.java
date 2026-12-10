package com.jarvis.agent.tool;

import com.jarvis.agent.model.ToolRiskLevel;
import java.util.Map;

/**
 * Contract implemented by every structured tool available to the Tejas AI brain.
 */
public interface AgentTool {

    String name();

    String description();

    Map<String, Object> parametersSchema();

    ToolRiskLevel riskLevel();

    default String summarizeForApproval(Map<String, Object> arguments) {
        return "Execute tool '%s' with arguments %s".formatted(name(), arguments);
    }

    /**
     * Optional preparation step executed BEFORE asking the user for approval (e.g. locating a
     * file, opening the messaging app, and attaching the draft preview without pressing Send).
     */
    default ToolExecutionResult prepareForApproval(ToolContext context, Map<String, Object> arguments) {
        return ToolExecutionResult.verifiedSuccess("", Map.of());
    }

    ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments);
}
