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
 * Approval-gated phone call tool: resolves contact/number first, handles duplicate contacts,
 * shows selected contact and phone number, and initiates call only after explicit confirmation.
 */
@Component
public class PhoneCallTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneCallTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_place_call";
    }

    @Override
    public String description() {
        return "Place a phone call on the paired Android phone. Resolves contact name, handles duplicate contacts by asking user to select one, shows selected contact and phone number, and initiates the call only after explicit confirmation. Reports unavailable telephony capability honestly.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "contactName", Map.of("type", "string", "description", "Contact name to call."),
                        "phoneNumber", Map.of("type", "string", "description", "Explicit phone number to call if already resolved or provided.")
                ),
                "required", List.of()
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.EXTERNAL_COMMUNICATION;
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        String contactName = WindowsAgentToolSupport.stringArg(arguments, "contactName");
        String phoneNumber = WindowsAgentToolSupport.stringArg(arguments, "phoneNumber");
        String target = !contactName.isBlank() && !phoneNumber.isBlank()
                ? contactName + " (" + phoneNumber + ")"
                : (!contactName.isBlank() ? contactName : phoneNumber);
        return "Place a phone call to " + (target.isBlank() ? "this contact" : target) + "?";
    }

    @Override
    public ToolExecutionResult prepareForApproval(ToolContext context, Map<String, Object> arguments) {
        Map<String, Object> params = buildParams(arguments, "prepare");
        if (!params.containsKey("contactName") && !params.containsKey("phoneNumber")) {
            return ToolExecutionResult.failed("contactName or phoneNumber is required to place a phone call.");
        }

        ToolExecutionResult prep = WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_place_call",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Prepared phone call details for confirmation."
        );
        if (!prep.success()) {
            return prep;
        }
        Map<String, Object> data = prep.data() != null ? new LinkedHashMap<>(prep.data()) : new LinkedHashMap<>();
        if (Boolean.TRUE.equals(data.get("needsClarification")) || Boolean.FALSE.equals(data.get("telephonySupported"))) {
            return new ToolExecutionResult(
                    false,
                    false,
                    String.valueOf(data.getOrDefault("message", "Clarification or telephony capability check failed.")),
                    data
            );
        }
        return prep;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        Map<String, Object> params = buildParams(arguments, "execute");
        if (!params.containsKey("contactName") && !params.containsKey("phoneNumber")) {
            return ToolExecutionResult.failed("contactName or phoneNumber is required to place a phone call.");
        }
        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_place_call",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Phone call initiated on paired Android device."
        );
    }

    private Map<String, Object> buildParams(Map<String, Object> arguments, String phase) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("phase", phase);
        String contactName = WindowsAgentToolSupport.stringArg(arguments, "contactName");
        String phoneNumber = WindowsAgentToolSupport.stringArg(arguments, "phoneNumber");
        if (!contactName.isBlank()) params.put("contactName", contactName);
        if (!phoneNumber.isBlank()) params.put("phoneNumber", phoneNumber);
        return params;
    }
}
