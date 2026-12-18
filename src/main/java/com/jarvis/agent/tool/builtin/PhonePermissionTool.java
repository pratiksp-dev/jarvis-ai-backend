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
 * Checks or requests Android runtime permissions on demand via PermissionManager.
 */
@Component
public class PhonePermissionTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhonePermissionTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_check_permissions";
    }

    @Override
    public String description() {
        return "Check or request specific Android runtime permissions (e.g. READ_CONTACTS, CALL_PHONE) on the paired mobile device.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "permissions", Map.of(
                                "type", "array",
                                "items", Map.of("type", "string"),
                                "description", "List of Android permission keys such as READ_CONTACTS or CALL_PHONE."
                        ),
                        "requestIfMissing", Map.of(
                                "type", "boolean",
                                "description", "If true, prompt the user on-device for any missing permissions."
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
        Map<String, Object> params = new LinkedHashMap<>();
        if (arguments != null) {
            if (arguments.get("permissions") != null) {
                params.put("permissions", arguments.get("permissions"));
            }
            if (arguments.get("requestIfMissing") != null) {
                params.put("requestIfMissing", arguments.get("requestIfMissing"));
            }
        }
        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_check_permissions",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Checked mobile permissions."
        );
    }
}
