package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Focuses an open desktop application window (such as Antigravity) after foreground verification
 * and pastes a prompt into its active input box, optionally submitting with Enter.
 */
@Component
public class SendAppPromptTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public SendAppPromptTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "send_app_prompt";
    }

    @Override
    public String description() {
        return "Focus an open desktop application window (for example 'Antigravity', 'VS Code', or 'Notepad') after verifying foreground focus, and write/paste a prompt into it. Optionally set submit=true to press Enter after pasting.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "appName", Map.of(
                                "type", "string",
                                "description", "Target application window/process name, e.g. 'Antigravity'."
                        ),
                        "prompt", Map.of(
                                "type", "string",
                                "description", "Prompt text to paste into the focused application window."
                        ),
                        "submit", Map.of(
                                "type", "boolean",
                                "description", "Whether to press Enter after pasting the prompt (default false)."
                        )
                ),
                "required", List.of("appName", "prompt")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String appName = WindowsAgentToolSupport.stringArg(arguments, "appName");
        if (appName.isBlank()) {
            appName = "Antigravity";
        }
        String prompt = WindowsAgentToolSupport.stringArg(arguments, "prompt");
        if (prompt.isBlank()) {
            return ToolExecutionResult.failed("prompt is required for send_app_prompt.");
        }
        boolean submit = arguments != null && Boolean.TRUE.equals(arguments.get("submit"));

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("appName", appName);
        params.put("prompt", prompt);
        params.put("submit", submit);

        String finalAppName = appName;
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "send_app_prompt",
                params,
                res -> Boolean.TRUE.equals(res.get("submitted"))
                        ? "Wrote and submitted your prompt in " + res.getOrDefault("windowTitle", finalAppName) + "."
                        : "Wrote your prompt into " + res.getOrDefault("windowTitle", finalAppName) + "."
        );
    }
}
