package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Approval-gated destructive tool for deleting files or folders inside approved Windows directories.
 */
@Component
public class DesktopDeleteFileTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public DesktopDeleteFileTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "delete_desktop_file";
    }

    @Override
    public String description() {
        return "Permanently delete a file or folder inside Desktop, Documents, or Downloads. Requires explicit user approval.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "targetPath", Map.of("type", "string", "description", "Exact file or folder path to permanently delete.")
                ),
                "required", List.of("targetPath")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.SENSITIVE_PRIVILEGED;
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        String targetPath = WindowsAgentToolSupport.stringArg(arguments, "targetPath");
        return "Permanently delete Windows path \"" + (targetPath.isBlank() ? "(unspecified)" : targetPath) + "\"?";
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String targetPath = WindowsAgentToolSupport.stringArg(arguments, "targetPath");
        if (targetPath.isBlank()) {
            return ToolExecutionResult.failed("targetPath is required.");
        }
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "delete_file",
                Map.of("targetPath", targetPath),
                res -> "Deleted and verified removal of " + res.getOrDefault("deletedPath", targetPath) + "."
        );
    }
}
