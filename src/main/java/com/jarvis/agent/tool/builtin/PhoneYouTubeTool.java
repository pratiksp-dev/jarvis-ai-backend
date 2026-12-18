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
 * Controls YouTube on the paired Android phone: open YouTube, search inside YouTube,
 * or select an appropriate result and attempt playback without Google search fallback or ad bypass.
 */
@Component
public class PhoneYouTubeTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneYouTubeTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_youtube_control";
    }

    @Override
    public String description() {
        return "Open YouTube, search for songs/videos inside YouTube's own search, or select a result and attempt playback on the paired Android phone. Never uses Google search as a substitute and never bypasses unskippable ads or access restrictions.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "action", Map.of(
                                "type", "string",
                                "description", "YouTube action: 'open', 'search', 'play', or 'search_and_play'."
                        ),
                        "query", Map.of(
                                "type", "string",
                                "description", "Song, artist, or video search query inside YouTube."
                        ),
                        "videoId", Map.of(
                                "type", "string",
                                "description", "Optional exact YouTube video ID if already known."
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
            action = "open";
        }
        String query = WindowsAgentToolSupport.stringArg(arguments, "query");
        String videoId = WindowsAgentToolSupport.stringArg(arguments, "videoId");
        if (!"open".equals(action) && query.isBlank() && videoId.isBlank()) {
            return ToolExecutionResult.failure("A query or videoId is required for YouTube " + action + ".");
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("action", action);
        if (!query.isBlank()) params.put("query", query);
        if (!videoId.isBlank()) params.put("videoId", videoId);

        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_youtube_control",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "YouTube action executed on mobile companion."
        );
    }
}
