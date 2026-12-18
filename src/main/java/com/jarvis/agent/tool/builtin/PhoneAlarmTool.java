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
 * Creates alarms via Android's official AlarmClock intents on the paired mobile phone,
 * supporting exact times, dates, repeat schedules, and clarification on ambiguous times.
 */
@Component
public class PhoneAlarmTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneAlarmTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_set_alarm";
    }

    @Override
    public String description() {
        return "Create an alarm using Android's official AlarmClock intent (supporting exact hour/minute, optional date, repeatDays, and label) or show existing alarms. Ask for clarification if the requested time (e.g. AM/PM) is ambiguous, and only report success if Android Clock accepted the request.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "action", Map.of("type", "string", "description", "'set_alarm' (default) or 'show_alarms'."),
                        "hour", Map.of("type", "integer", "description", "24-hour value (0-23)."),
                        "minute", Map.of("type", "integer", "description", "Minute value (0-59)."),
                        "label", Map.of("type", "string", "description", "Optional alarm label/message."),
                        "date", Map.of("type", "string", "description", "Optional ISO date YYYY-MM-DD if targeting a specific day."),
                        "repeatDays", Map.of(
                                "type", "array",
                                "items", Map.of("type", "string"),
                                "description", "Optional repeat days e.g. ['MONDAY','TUESDAY'] or ['DAILY']."
                        ),
                        "isAmbiguous", Map.of("type", "boolean", "description", "Set true if the user's time lacked AM/PM and needs clarification."),
                        "skipUi", Map.of("type", "boolean", "description", "Whether to request AlarmClock EXTRA_SKIP_UI when supported.")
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
            action = "set_alarm";
        }
        if ("set_alarm".equals(action) && Boolean.TRUE.equals(arguments != null ? arguments.get("isAmbiguous") : null)) {
            return new ToolExecutionResult(
                    false,
                    false,
                    "The alarm time is ambiguous (AM or PM not specified). Please clarify whether you mean AM or PM.",
                    Map.of("needsClarification", true, "reason", "AMBIGUOUS_TIME")
            );
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("action", action);
        if (arguments != null) {
            if (arguments.get("hour") != null) params.put("hour", arguments.get("hour"));
            if (arguments.get("minute") != null) params.put("minute", arguments.get("minute"));
            String label = WindowsAgentToolSupport.stringArg(arguments, "label");
            if (!label.isBlank()) params.put("label", label);
            String date = WindowsAgentToolSupport.stringArg(arguments, "date");
            if (!date.isBlank()) params.put("date", date);
            if (arguments.get("repeatDays") != null) params.put("repeatDays", arguments.get("repeatDays"));
            if (arguments.get("skipUi") != null) params.put("skipUi", arguments.get("skipUi"));
        }

        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_set_alarm",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Alarm request processed by Android Clock."
        );
    }
}
