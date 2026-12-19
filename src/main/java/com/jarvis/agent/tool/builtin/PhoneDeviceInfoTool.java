package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Reads structured Android device telemetry (battery, charging state, network/Wi-Fi,
 * model, Android version, storage, memory, timezone, and supported capabilities).
 */
@Component
public class PhoneDeviceInfoTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneDeviceInfoTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_get_device_info";
    }

    @Override
    public String description() {
        return "Retrieve live Android phone status including battery percentage, charging state, battery health, Wi-Fi and internet connectivity, device model, Android version, available/total storage, memory info, local time/timezone, and supported capabilities.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(),
                "required", List.of()
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_get_device_info",
                Map.of(),
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Retrieved Android device status."
        );
    }
}
