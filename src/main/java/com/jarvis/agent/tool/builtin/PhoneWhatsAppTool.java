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
 * Approval-gated WhatsApp messaging tool for the Android mobile companion.
 * Prepares exact recipient and message for explicit confirmation, opens the WhatsApp conversation,
 * and distinguishes prepared, user_submitted, and delivery_confirmed states honestly.
 */
@Component
public class PhoneWhatsAppTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneWhatsAppTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_whatsapp_message";
    }

    @Override
    public String description() {
        return "Resolve a WhatsApp contact/number, prepare the exact message, show recipient and full message for explicit confirmation, and open the WhatsApp conversation on the paired Android phone. Never claims a message was sent merely because WhatsApp opened.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "recipient", Map.of("type", "string", "description", "Contact name or recipient label."),
                        "phoneNumber", Map.of("type", "string", "description", "Phone number with country code if known."),
                        "message", Map.of("type", "string", "description", "Exact message text to prepare.")
                ),
                "required", List.of("message")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.EXTERNAL_COMMUNICATION;
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        String recipient = WindowsAgentToolSupport.stringArg(arguments, "recipient");
        String phoneNumber = WindowsAgentToolSupport.stringArg(arguments, "phoneNumber");
        String message = WindowsAgentToolSupport.stringArg(arguments, "message");
        String target = !recipient.isBlank() ? recipient : phoneNumber;
        String preview = message.length() > 120 ? message.substring(0, 117) + "..." : message;
        return "Open WhatsApp for " + (target.isBlank() ? "recipient" : target) + " with message: \"" + preview + "\"?";
    }

    @Override
    public ToolExecutionResult prepareForApproval(ToolContext context, Map<String, Object> arguments) {
        Map<String, Object> params = buildParams(arguments, "prepare");
        if (!params.containsKey("recipient") && !params.containsKey("phoneNumber")) {
            return ToolExecutionResult.failed("recipient or phoneNumber is required for WhatsApp messaging.");
        }
        if (!params.containsKey("message")) {
            return ToolExecutionResult.failed("message is required for WhatsApp messaging.");
        }

        ToolExecutionResult prep = WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_whatsapp_message",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Prepared WhatsApp message for explicit confirmation."
        );
        if (!prep.success()) {
            return prep;
        }
        Map<String, Object> data = prep.data() != null ? new LinkedHashMap<>(prep.data()) : new LinkedHashMap<>();
        if (Boolean.TRUE.equals(data.get("needsClarification"))) {
            return new ToolExecutionResult(
                    false,
                    false,
                    String.valueOf(data.getOrDefault("message", "Multiple contacts matched; please clarify.")),
                    data
            );
        }
        return prep;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        Map<String, Object> params = buildParams(arguments, "execute");
        if (!params.containsKey("recipient") && !params.containsKey("phoneNumber")) {
            return ToolExecutionResult.failed("recipient or phoneNumber is required for WhatsApp messaging.");
        }
        if (!params.containsKey("message")) {
            return ToolExecutionResult.failed("message is required for WhatsApp messaging.");
        }

        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_whatsapp_message",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Opened WhatsApp conversation with prepared message (awaiting user submission)."
        );
    }

    private Map<String, Object> buildParams(Map<String, Object> arguments, String phase) {
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("phase", phase);
        String recipient = WindowsAgentToolSupport.stringArg(arguments, "recipient");
        String phoneNumber = WindowsAgentToolSupport.stringArg(arguments, "phoneNumber");
        String message = WindowsAgentToolSupport.stringArg(arguments, "message");
        if (!recipient.isBlank()) params.put("recipient", recipient);
        if (!phoneNumber.isBlank()) params.put("phoneNumber", phoneNumber);
        if (!message.isBlank()) params.put("message", message);
        return params;
    }
}
