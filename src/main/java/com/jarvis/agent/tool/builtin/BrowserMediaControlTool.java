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
 * Action-only media control tool (play music/video on YouTube, pause, toggle, next, or skip an available ad).
 */
@Component
public class BrowserMediaControlTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public BrowserMediaControlTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "browser_media_control";
    }

    @Override
    public String description() {
        return "Action-only: play a song/video on YouTube (opens YouTube, searches, clicks the video to play, and enables automatic YouTube ad-skipping), search within YouTube, control playback (play, pause, toggle, next, fullscreen, exit_fullscreen, skip_ad), or toggle background ad-skipping (auto_skip_ads, stop_auto_skip). Always use action='play' whenever the user asks to PLAY a song/video.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "action", Map.of("type", "string", "description", "Control action: play, search, pause, toggle, next, fullscreen, exit_fullscreen, skip_ad, auto_skip_ads, or stop_auto_skip."),
                        "query", Map.of("type", "string", "description", "Song or video query when playing or searching on YouTube.")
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
        String action = WindowsAgentToolSupport.stringArg(arguments, "action");
        if (action.isBlank()) {
            action = "play";
        }
        String query = WindowsAgentToolSupport.stringArg(arguments, "query");
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("action", action);
        if (!query.isBlank()) {
            params.put("query", query);
        }
        String finalAction = action;
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "browser_media_control",
                params,
                res -> {
                    if ("skip_ad".equalsIgnoreCase(finalAction)) {
                        boolean skipped = Boolean.TRUE.equals(res.get("skipped"));
                        return skipped
                                ? "Skipped the active YouTube ad and kept automatic skippable-ad watching active."
                                : "Checked the active YouTube tab (no skip button visible right now) and kept automatic ad-skip watching active.";
                    }
                    if ("auto_skip_ads".equalsIgnoreCase(finalAction)) {
                        return "Automatic YouTube skippable-ad watcher is now active on your open YouTube tab.";
                    }
                    if ("stop_auto_skip".equalsIgnoreCase(finalAction)) {
                        return "Stopped the automatic YouTube ad-skip watcher.";
                    }
                    if ("play".equalsIgnoreCase(finalAction) && !query.isBlank()) {
                        boolean started = Boolean.TRUE.equals(res.get("playbackStarted"));
                        return started
                                ? "Started playing '" + query + "' on YouTube (" + res.getOrDefault("url", "")
                                        + ") with automatic skippable-ad watching enabled."
                                : "Searched YouTube for '" + query + "', but could not verify automatic video playback.";
                    }
                    return "Media action '" + res.getOrDefault("action", finalAction) + "' executed on browser tab.";
                }
        );
    }
}
