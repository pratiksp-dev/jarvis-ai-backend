package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Exposes the device's verified local clock and IANA timezone.
 */
@Component
public class DeviceTimeTool implements AgentTool {

    @Override
    public String name() {
        return "get_device_time";
    }

    @Override
    public String description() {
        return "Get the user's current local date, time, and timezone from their active device.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of("type", "object", "properties", Map.of());
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String localTime = context.localTime() != null ? context.localTime() : "unavailable";
        String timeZone = context.timeZone() != null ? context.timeZone() : "UTC";
        return ToolExecutionResult.verifiedSuccess(
                "Local time: %s (%s)".formatted(localTime, timeZone),
                Map.of("localTime", localTime, "timeZone", timeZone)
        );
    }
}
