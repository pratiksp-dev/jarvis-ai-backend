package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Controls media playback (play, pause, resume, next, previous) and supported audio volume controls
 * on the paired Android phone.
 */
@Component
public class PhoneMediaControlTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneMediaControlTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_media_control";
    }

    @Override
    public String description() {
        return "Control media playback (play, pause, resume, toggle, next, previous) and supported volume levels (volume_up, volume_down, mute, unmute, set_volume) on the paired Android phone, with playback verification when reliable evidence is available.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "action", Map.of(
                                "type", "string",
                                "description", "One of: play, pause, resume, toggle, next, previous, volume_up, volume_down, mute, unmute, set_volume."
                        ),
                        "level", Map.of(
                                "type", "integer",
                                "description", "Target media volume percentage (0-100) when action is set_volume."
                        )
                ),
                "required", List.of("action")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String action = WindowsAgentToolSupport.stringArg(arguments, "action").toLowerCase(Locale.ROOT);
        if (action.isBlank()) {
            return ToolExecutionResult.failure("action is required for phone_media_control.");
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("action", action);
        if (arguments != null && arguments.get("level") != null) {
            params.put("level", arguments.get("level"));
        }

        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_media_control",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Media control '" + action + "' executed on mobile companion."
        );
    }
}
