package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.conversation.service.ConversationService;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Approval-gated destructive tool that permanently deletes a saved conversation after confirmation.
 */
@Component
public class DeleteConversationTool implements AgentTool {

    private final ConversationService conversationService;
    private final ConversationRepository conversationRepository;

    public DeleteConversationTool(
            ConversationService conversationService,
            ConversationRepository conversationRepository
    ) {
        this.conversationService = conversationService;
        this.conversationRepository = conversationRepository;
    }

    @Override
    public String name() {
        return "delete_conversation";
    }

    @Override
    public String description() {
        return "Permanently delete a saved conversation thread by numeric conversationId. Requires explicit user approval.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "conversationId", Map.of(
                                "type", "integer",
                                "description", "Numeric ID of the conversation to permanently delete (must not be the active conversation)."
                        )
                ),
                "required", java.util.List.of("conversationId")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.SENSITIVE_PRIVILEGED;
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        Long targetId = parseConversationId(arguments);
        if (targetId == null) {
            return "Permanently delete a saved conversation (invalid ID)";
        }
        Optional<Conversation> conv = conversationRepository.findById(targetId);
        String title = conv.map(Conversation::getTitle).orElse("Unknown");
        return "Permanently delete conversation #%d (\"%s\") and all its messages?".formatted(targetId, title);
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        Long targetId = parseConversationId(arguments);
        if (targetId == null) {
            return ToolExecutionResult.failed("Valid numeric conversationId is required.");
        }
        if (targetId.equals(context.conversationId())) {
            return ToolExecutionResult.failed(
                    "Cannot delete the active conversation (#%d) currently running this task."
                            .formatted(targetId)
            );
        }
        conversationService.deleteConversation(targetId);
        boolean stillExists = conversationRepository.existsById(targetId);
        if (stillExists) {
            return ToolExecutionResult.failed("Verification failed: conversation #%d still exists.".formatted(targetId));
        }
        return ToolExecutionResult.verifiedSuccess(
                "Conversation #%d was permanently deleted and verified removed.".formatted(targetId),
                Map.of("deletedConversationId", targetId, "verifiedRemoved", true)
        );
    }

    private Long parseConversationId(Map<String, Object> arguments) {
        if (arguments == null || arguments.get("conversationId") == null) {
            return null;
        }
        Object raw = arguments.get("conversationId");
        if (raw instanceof Number num) {
            return num.longValue();
        }
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
