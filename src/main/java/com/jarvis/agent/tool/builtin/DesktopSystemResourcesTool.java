package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Reads live CPU, RAM, OS, and uptime metrics from the local Windows PC via windows-agent.
 */
@Component
public class DesktopSystemResourcesTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public DesktopSystemResourcesTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "get_desktop_resources";
    }

    @Override
    public String description() {
        return "Get live Windows PC CPU, RAM usage, uptime, and operating system metrics.";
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
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "get_system_resources",
                Map.of(),
                res -> "RAM used: " + res.getOrDefault("memoryUsedPercent", "?") + "% ("
                        + res.getOrDefault("usedMemoryGb", "?") + "/" + res.getOrDefault("totalMemoryGb", "?")
                        + " GB), CPU cores: " + res.getOrDefault("cpuCount", "?") + "."
        );
    }
}
