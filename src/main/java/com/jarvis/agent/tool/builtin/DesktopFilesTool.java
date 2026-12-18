package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.LinkedHashMap;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Lists or searches files and folders inside approved Windows user directories (Desktop, Documents, Downloads).
 */
@Component
public class DesktopFilesTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public DesktopFilesTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "find_desktop_files";
    }

    @Override
    public String description() {
        return "Read-only text listing/search of files inside Desktop, Documents, or Downloads. Does NOT open Windows File Explorer on screen. Whenever the user asks to OPEN a folder on screen, call open_desktop_folder instead and NEVER claim File Explorer opened unless open_desktop_folder succeeded.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string", "description", "Filename substring to search for across approved folders."),
                        "folderPath", Map.of("type", "string", "description", "Folder path to list (inside Desktop, Documents, or Downloads)."),
                        "rootName", Map.of("type", "string", "description", "Optional root path/name when searching."),
                        "limit", Map.of("type", "integer", "description", "Maximum entries/matches to return.")
                )
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String query = WindowsAgentToolSupport.stringArg(arguments, "query");
        String folderPath = WindowsAgentToolSupport.stringArg(arguments, "folderPath");
        String rootName = WindowsAgentToolSupport.stringArg(arguments, "rootName");
        Object limit = arguments != null ? arguments.get("limit") : null;

        Map<String, Object> params = new LinkedHashMap<>();
        if (!query.isBlank()) {
            params.put("query", query);
            if (!rootName.isBlank()) {
                params.put("rootName", rootName);
            }
            if (limit instanceof Number n) {
                params.put("limit", n.intValue());
            }
            return WindowsAgentToolSupport.invokeAgent(
                    windowsAgentClient,
                    context,
                    "find_files",
                    params,
                    res -> "Found " + res.getOrDefault("count", 0) + " matching file(s) for '" + query + "'."
            );
        }

        if (!folderPath.isBlank()) {
            params.put("folderPath", folderPath);
        }
        if (limit instanceof Number n) {
            params.put("limit", n.intValue());
        }
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "list_files",
                params,
                res -> "Listed " + res.getOrDefault("count", 0) + " item(s) in " + res.getOrDefault("directory", "folder") + "."
        );
    }
}
