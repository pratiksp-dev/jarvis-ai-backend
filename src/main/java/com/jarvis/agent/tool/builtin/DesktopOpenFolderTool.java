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
 * Opens an approved Windows folder (Desktop, Documents, Downloads, or subfolders such as 'jarvis')
 * visibly in Windows File Explorer on the user's screen.
 */
@Component
public class DesktopOpenFolderTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public DesktopOpenFolderTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "open_desktop_folder";
    }

    @Override
    public String description() {
        return "Open a folder visibly in Windows File Explorer on the user's screen (for example 'Downloads', 'Desktop', 'Documents', 'GTA V', 'jarvis', or any subfolder inside personal folders). ALWAYS use this tool whenever the user asks to OPEN a folder on screen.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "folderPath", Map.of(
                                "type", "string",
                                "description", "Folder name or path inside approved personal folders (e.g. 'Downloads', 'Desktop', 'Documents', or 'jarvis')."
                        )
                )
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String folderPath = WindowsAgentToolSupport.stringArg(arguments, "folderPath");
        Map<String, Object> params = new LinkedHashMap<>();
        if (!folderPath.isBlank()) {
            params.put("folderPath", folderPath);
        }
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "open_folder",
                params,
                res -> "Opened " + res.getOrDefault("directory", folderPath.isBlank() ? "folder" : folderPath)
                        + " in Windows File Explorer."
        );
    }
}
