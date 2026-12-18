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
 * Discovers installed non-quarantined Windows applications dynamically from StartApps, Start Menu
 * shortcuts, and Windows App Paths registry keys without screenshots or arbitrary shell execution.
 */
@Component
public class DiscoverAppsTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public DiscoverAppsTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "discover_installed_apps";
    }

    @Override
    public String description() {
        return "Dynamically discover, search, or refresh installed Windows applications (StartApps, Start Menu shortcuts, App Paths) without capturing the screen.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of(
                                "type", "string",
                                "description", "Optional application name or keyword to search for."
                        ),
                        "refresh", Map.of(
                                "type", "boolean",
                                "description", "Set true to bypass the short in-memory inventory cache and rescan Windows."
                        ),
                        "limit", Map.of(
                                "type", "integer",
                                "description", "Maximum number of matching applications to return (default 25)."
                        )
                ),
                "required", List.of()
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String query = WindowsAgentToolSupport.stringArg(arguments, "query");
        boolean refresh = arguments != null && Boolean.TRUE.equals(arguments.get("refresh"));
        int limit = arguments != null && arguments.get("limit") instanceof Number num
                ? num.intValue()
                : 25;

        Map<String, Object> params = new LinkedHashMap<>();
        if (!query.isBlank()) {
            params.put("query", query);
        }
        params.put("refresh", refresh);
        params.put("limit", limit);

        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "discover_apps",
                params,
                res -> {
                    Object count = res.getOrDefault("count", 0);
                    return query.isBlank()
                            ? "Discovered " + count + " installed non-quarantined Windows application(s)."
                            : "Found " + count + " installed Windows application(s) matching '" + query + "'.";
                }
        );
    }
}
