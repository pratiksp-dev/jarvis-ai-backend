package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.nio.file.Path;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Approval-gated external communication tool for sending files or messages across WhatsApp,
 * Telegram, Gmail, or Email/system apps through the authenticated local Windows companion agent.
 */
@Component
public class ShareSendTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;

    public ShareSendTool(WindowsAgentClient windowsAgentClient) {
        this.windowsAgentClient = windowsAgentClient;
    }

    @Override
    public String name() {
        return "send_file_or_message";
    }

    @Override
    public String description() {
        return "Send a local file (from Desktop, Downloads, Documents, Pictures, or Videos) and/or a text message via installed WhatsApp Desktop app (preferred), WhatsApp Web, Telegram, Gmail, Outlook/Email, or Windows Share. Attaches drafts before requesting send confirmation.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "platform", Map.of(
                                "type", "string",
                                "description", "Target platform: whatsapp (prefers installed WhatsApp app), whatsapp_app, whatsapp_web, telegram, gmail, outlook, email, or windows_share."
                        ),
                        "recipient", Map.of(
                                "type", "string",
                                "description", "Contact name, phone number (with country code if unsaved), or email address."
                        ),
                        "filePath", Map.of(
                                "type", "string",
                                "description", "Filename or path in Desktop, Downloads, Documents, Pictures, or Videos (e.g. 'Downloads/signature.jpg' or 'signature.jpg')."
                        ),
                        "message", Map.of(
                                "type", "string",
                                "description", "Text message, email body, or caption for the attached file."
                        ),
                        "subject", Map.of(
                                "type", "string",
                                "description", "Optional email subject line when platform is gmail, outlook, or email."
                        )
                ),
                "required", List.of("platform")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.EXTERNAL_COMMUNICATION;
    }

    @Override
    public ToolExecutionResult prepareForApproval(ToolContext context, Map<String, Object> arguments) {
        Map<String, Object> params = buildAgentParams(arguments);
        params.put("phase", "prepare");
        ToolExecutionResult prep = WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "send_file_or_message",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Prepared draft before confirmation."
        );
        if (!prep.success()) {
            return prep;
        }
        Map<String, Object> data = new LinkedHashMap<>();
        if (prep.data() != null) {
            data.putAll(prep.data());
        }
        if (Boolean.TRUE.equals(data.get("needsLogin"))) {
            return new ToolExecutionResult(
                    false,
                    false,
                    String.valueOf(data.getOrDefault("message", "Sign-in is required before sending.")),
                    data
            );
        }
        data.put("phase", "confirm_send");
        return ToolExecutionResult.verifiedSuccess(prep.summary(), data);
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        String channelArg = WindowsAgentToolSupport.stringArg(arguments, "channel");
        String platformArg = WindowsAgentToolSupport.stringArg(arguments, "platform");
        String platform = formatPlatformName(!channelArg.isBlank() ? channelArg : platformArg);
        String recipient = WindowsAgentToolSupport.stringArg(arguments, "recipient");
        String filePath = WindowsAgentToolSupport.stringArg(arguments, "filePath");

        String fileLabel = "";
        if (!filePath.isBlank()) {
            try {
                fileLabel = Path.of(filePath).getFileName().toString();
            } catch (Exception ex) {
                fileLabel = filePath;
            }
        }

        String what = !fileLabel.isBlank() ? fileLabel : "that message";
        boolean attached = arguments != null && Boolean.TRUE.equals(arguments.get("fileAttached"));
        boolean clipboardReady = arguments != null && Boolean.TRUE.equals(arguments.get("clipboardReady"));

        if (attached && !recipient.isBlank()) {
            return "I've attached " + what + " for " + recipient + " on " + platform + ". Are you sure you want to send it?";
        }
        if (clipboardReady && !recipient.isBlank()) {
            return "I've opened " + platform + " and copied " + what + " for " + recipient + ". Are you sure you want to send it?";
        }
        if (!recipient.isBlank()) {
            return "Are you sure you want to send " + what + " to " + recipient + " on " + platform + "?";
        }
        return "Are you sure you want to share " + what + " via " + platform + "?";
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        Map<String, Object> params = buildAgentParams(arguments);
        if (!params.containsKey("filePath") && !params.containsKey("message") && !params.containsKey("phase")) {
            return ToolExecutionResult.failed("Either filePath or message is required.");
        }
        String finalPlatform = formatPlatformName(WindowsAgentToolSupport.stringArg(arguments, "platform"));
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                context,
                "send_file_or_message",
                params,
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Submitted share on " + finalPlatform + "."
        );
    }

    private Map<String, Object> buildAgentParams(Map<String, Object> arguments) {
        String platform = WindowsAgentToolSupport.stringArg(arguments, "platform");
        if (platform.isBlank()) {
            platform = "whatsapp";
        }
        String channel = WindowsAgentToolSupport.stringArg(arguments, "channel");
        String recipient = WindowsAgentToolSupport.stringArg(arguments, "recipient");
        String filePath = WindowsAgentToolSupport.stringArg(arguments, "filePath");
        String message = WindowsAgentToolSupport.stringArg(arguments, "message");
        String subject = WindowsAgentToolSupport.stringArg(arguments, "subject");
        String phase = WindowsAgentToolSupport.stringArg(arguments, "phase");

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("platform", platform);
        if (!channel.isBlank()) {
            params.put("channel", channel);
        }
        if (!recipient.isBlank()) {
            params.put("recipient", recipient);
        }
        if (!filePath.isBlank()) {
            params.put("filePath", filePath);
        }
        if (!message.isBlank()) {
            params.put("message", message);
        }
        if (!subject.isBlank()) {
            params.put("subject", subject);
        }
        if (!phase.isBlank()) {
            params.put("phase", phase);
        }
        return params;
    }

    private String formatPlatformName(String raw) {
        if (raw == null || raw.isBlank()) {
            return "WhatsApp";
        }
        return switch (raw.trim().toLowerCase(Locale.ROOT)) {
            case "whatsapp", "whatsapp_app", "whatsapp_web" -> "WhatsApp";
            case "telegram" -> "Telegram";
            case "gmail" -> "Gmail";
            case "outlook" -> "Outlook";
            case "email", "mail" -> "Email";
            case "windows_share", "share" -> "Windows Share";
            default -> raw.trim();
        };
    }
}
