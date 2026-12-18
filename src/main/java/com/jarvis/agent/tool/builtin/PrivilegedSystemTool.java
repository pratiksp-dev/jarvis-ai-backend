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
 * Approval-gated privileged Windows system tool supporting only fixed, validated admin actions
 * (invoking native Windows UAC elevation where required, with zero arbitrary shell execution).
 */
@Component
public class PrivilegedSystemTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public PrivilegedSystemTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "privileged_system_action";
    }

    @Override
    public String description() {
        return "Approval-gated Windows admin/system action: reconnect_bluetooth_device, restart_bluetooth_service, toggle_wifi, flush_dns, lock_pc, sleep_pc, restart_pc, or shutdown_pc. Triggers confirmation and Windows UAC where needed.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "action", Map.of(
                                "type", "string",
                                "description", "One of: reconnect_bluetooth_device, restart_bluetooth_service, toggle_wifi, flush_dns, lock_pc, sleep_pc, restart_pc, shutdown_pc."
                        ),
                        "deviceName", Map.of(
                                "type", "string",
                                "description", "Paired Bluetooth device name when action='reconnect_bluetooth_device'."
                        ),
                        "state", Map.of(
                                "type", "string",
                                "description", "'on' or 'off' when action='toggle_wifi'."
                        )
                ),
                "required", List.of("action")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.SENSITIVE_PRIVILEGED;
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        String action = WindowsAgentToolSupport.stringArg(arguments, "action");
        String deviceName = WindowsAgentToolSupport.stringArg(arguments, "deviceName");
        String state = WindowsAgentToolSupport.stringArg(arguments, "state");
        String target = deviceName.isBlank() ? "this Bluetooth device" : deviceName;
        String wifiState = state.isBlank() ? "on or off" : state;
        return switch (action.toLowerCase()) {
            case "reconnect_bluetooth_device" -> "Are you sure you want to connect to " + target + "?";
            case "restart_bluetooth_service" -> "Are you sure you want to restart Bluetooth on your computer?";
            case "toggle_wifi" -> "Are you sure you want to turn Wi-Fi " + wifiState + "?";
            case "flush_dns" -> "Are you sure you want to refresh your network settings?";
            case "lock_pc" -> "Are you sure you want to lock your computer?";
            case "sleep_pc" -> "Are you sure you want to put your computer to sleep?";
            case "restart_pc" -> "Are you sure you want to restart your computer?";
            case "shutdown_pc" -> "Are you sure you want to shut down your computer?";
            default -> "Are you sure you want to run this system change?";
        };
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String action = WindowsAgentToolSupport.stringArg(arguments, "action");
        if (action.isBlank()) {
            return ToolExecutionResult.failed("action is required for privileged_system_action.");
        }
        String deviceName = WindowsAgentToolSupport.stringArg(arguments, "deviceName");
        String state = WindowsAgentToolSupport.stringArg(arguments, "state");

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("action", action);
        if (!deviceName.isBlank()) {
            params.put("deviceName", deviceName);
        }
        if (!state.isBlank()) {
            params.put("state", state);
        }

        String finalAction = action;
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "privileged_system_action",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Executed privileged Windows action '" + finalAction + "'."
        );
    }
}
