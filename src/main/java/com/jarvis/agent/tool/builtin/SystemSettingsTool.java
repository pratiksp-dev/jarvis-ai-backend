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
 * Low-risk reversible Windows Settings and non-privileged hardware status/audio control tool.
 */
@Component
public class SystemSettingsTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public SystemSettingsTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "system_settings_action";
    }

    @Override
    public String description() {
        return "Open allowlisted Windows Settings pages (bluetooth, wifi, sound, display, power, apps, privacy, updates, cast, main), turn Bluetooth on or off (toggle_bluetooth), connect a Bluetooth device automatically without admin prompt, list paired Bluetooth or audio devices, or control system volume/mute.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "action", Map.of(
                                "type", "string",
                                "description", "One of: open_setting, toggle_bluetooth, connect_bluetooth, list_bluetooth_devices, list_audio_devices, set_volume, volume_mute, volume_unmute."
                        ),
                        "setting", Map.of(
                                "type", "string",
                                "description", "For open_setting: bluetooth, wifi, sound, display, power, apps, privacy, updates, cast, network, or settings."
                        ),
                        "state", Map.of(
                                "type", "string",
                                "description", "For toggle_bluetooth: 'on' or 'off'."
                        ),
                        "deviceName", Map.of(
                                "type", "string",
                                "description", "For connect_bluetooth: Bluetooth device name (e.g. 'Portronics Dash 10')."
                        ),
                        "level", Map.of(
                                "type", "integer",
                                "description", "For set_volume: master speaker volume percentage 0 to 100."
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
        String action = WindowsAgentToolSupport.stringArg(arguments, "action");
        if (action.isBlank()) {
            return ToolExecutionResult.failed("action is required for system_settings_action.");
        }
        String setting = WindowsAgentToolSupport.stringArg(arguments, "setting");
        String state = WindowsAgentToolSupport.stringArg(arguments, "state");
        String deviceName = WindowsAgentToolSupport.stringArg(arguments, "deviceName");
        Object level = arguments != null ? arguments.get("level") : null;

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("action", action);
        if (!setting.isBlank()) {
            params.put("setting", setting);
        }
        if (!state.isBlank()) {
            params.put("state", state);
        }
        if (!deviceName.isBlank()) {
            params.put("deviceName", deviceName);
        }
        if (level instanceof Number num) {
            params.put("level", num.intValue());
        }

        String finalAction = action;
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "system_settings_action",
                params,
                res -> switch (finalAction.toLowerCase()) {
                    case "open_setting" -> "Opened Windows " + res.getOrDefault("label", setting) + " settings.";
                    case "toggle_bluetooth", "connect_bluetooth" -> res.get("message") != null
                            ? String.valueOf(res.get("message"))
                            : "Updated Bluetooth settings.";
                    case "list_bluetooth_devices" -> "Found " + res.getOrDefault("count", 0) + " Windows Bluetooth device(s).";
                    case "list_audio_devices" -> "Found " + res.getOrDefault("count", 0) + " Windows audio device(s).";
                    case "set_volume" -> "Set Windows master volume to " + res.getOrDefault("volumePercent", level) + "%.";
                    case "volume_mute" -> "Muted Windows master volume.";
                    case "volume_unmute" -> "Unmuted Windows master volume.";
                    default -> "Executed system settings action '" + finalAction + "'.";
                }
        );
    }
}
