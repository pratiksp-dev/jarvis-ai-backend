package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Explicit inspection tool that reads visible text of the single active Tejas browser tab
 * ONLY when the user explicitly requests summarizing or reading the currently open page.
 */
@Component
public class InspectOpenTabTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public InspectOpenTabTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "inspect_open_browser_tab";
    }

    @Override
    public String description() {
        return "Explicit inspection ONLY: read visible text from the active Tejas browser tab ONLY when the user explicitly asks to read or summarize the currently open webpage.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "question", Map.of("type", "string", "description", "Specific question to answer from the open tab text.")
                )
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        windowsAgentClient.setScreenInspecting(true);
        try {
            return WindowsAgentToolSupport.invokeAgent(
                    windowsAgentClient,
                    context,
                    "inspect_open_browser_tab",
                    Map.of(),
                    res -> "Read open tab '" + res.getOrDefault("title", "Untitled") + "' (" + res.getOrDefault("url", "") + ")."
            );
        } finally {
            windowsAgentClient.setScreenInspecting(false);
        }
    }
}
