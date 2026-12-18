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
 * Opens an installed Android application on the paired mobile companion device.
 */
@Component
public class PhoneLaunchAppTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneLaunchAppTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_launch_app";
    }

    @Override
    public String description() {
        return "Open an installed application on the paired Android mobile phone (e.g. Pixel 10 Pro XL) by app name or package name.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "appName", Map.of("type", "string", "description", "Human-readable app name, e.g. 'Spotify', 'Camera', 'Clock', 'WhatsApp'."),
                        "packageName", Map.of("type", "string", "description", "Optional exact Android package name, e.g. 'com.google.android.youtube'.")
                ),
                "required", List.of("appName")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String appName = WindowsAgentToolSupport.stringArg(arguments, "appName");
        String packageName = WindowsAgentToolSupport.stringArg(arguments, "packageName");
        if (appName.isBlank() && packageName.isBlank()) {
            return ToolExecutionResult.failure("appName or packageName is required to open an Android app.");
        }
        Map<String, Object> params = new LinkedHashMap<>();
        if (!appName.isBlank()) params.put("appName", appName);
        if (!packageName.isBlank()) params.put("packageName", packageName);

        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_launch_app",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Opened Android application."
        );
    }
}
