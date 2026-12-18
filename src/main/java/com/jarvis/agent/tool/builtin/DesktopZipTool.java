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
 * Creates or extracts ZIP archives inside approved Windows directories.
 */
@Component
public class DesktopZipTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public DesktopZipTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "manage_desktop_zip";
    }

    @Override
    public String description() {
        return "Create a ZIP archive from a file/folder or extract an existing ZIP file inside Desktop, Documents, or Downloads.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "operation", Map.of("type", "string", "description", "Operation: 'create' or 'extract'."),
                        "sourcePath", Map.of("type", "string", "description", "File or folder path to compress when operation='create'."),
                        "zipPath", Map.of("type", "string", "description", "Target or source .zip file path."),
                        "destinationFolder", Map.of("type", "string", "description", "Optional extraction folder when operation='extract'.")
                ),
                "required", List.of("operation")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String operation = WindowsAgentToolSupport.stringArg(arguments, "operation").toLowerCase();
        String sourcePath = WindowsAgentToolSupport.stringArg(arguments, "sourcePath");
        String zipPath = WindowsAgentToolSupport.stringArg(arguments, "zipPath");
        String destinationFolder = WindowsAgentToolSupport.stringArg(arguments, "destinationFolder");

        if ("create".equals(operation)) {
            if (sourcePath.isBlank()) {
                return ToolExecutionResult.failed("sourcePath is required to create a ZIP archive.");
            }
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("sourcePath", sourcePath);
            if (!zipPath.isBlank()) {
                params.put("zipPath", zipPath);
            }
            return WindowsAgentToolSupport.invokeAgent(
                    windowsAgentClient,
                    context,
                    "create_zip",
                    params,
                    res -> "Created ZIP archive at " + res.getOrDefault("zipPath", zipPath) + "."
            );
        }

        if ("extract".equals(operation)) {
            String targetZip = !zipPath.isBlank() ? zipPath : sourcePath;
            if (targetZip.isBlank()) {
                return ToolExecutionResult.failed("zipPath is required to extract a ZIP archive.");
            }
            Map<String, Object> params = new LinkedHashMap<>();
            params.put("zipPath", targetZip);
            if (!destinationFolder.isBlank()) {
                params.put("destinationFolder", destinationFolder);
            }
            return WindowsAgentToolSupport.invokeAgent(
                    windowsAgentClient,
                    context,
                    "extract_zip",
                    params,
                    res -> "Extracted ZIP to " + res.getOrDefault("destinationFolder", "destination") + "."
            );
        }

        return ToolExecutionResult.failed("operation must be 'create' or 'extract'.");
    }
}
