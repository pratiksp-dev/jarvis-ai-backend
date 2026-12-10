package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.conversation.dto.ConversationSummaryResponse;
import com.jarvis.conversation.service.ConversationService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Lists recent persisted conversation threads (read-only) so Tejas can reference or manage threads.
 */
@Component
public class ListConversationsTool implements AgentTool {

    private final ConversationService conversationService;

    public ListConversationsTool(ConversationService conversationService) {
        this.conversationService = conversationService;
    }

    @Override
    public String name() {
        return "list_conversations";
    }

    @Override
    public String description() {
        return "List recent saved conversation threads with their numeric ID, title, and message count.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of("type", "object", "properties", Map.of());
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        List<ConversationSummaryResponse> list = conversationService.listConversations(0, 10).getContent();
        List<Map<String, Object>> rows = list.stream()
                .map(c -> Map.<String, Object>of(
                        "id", c.id(),
                        "title", c.title(),
                        "messageCount", c.messageCount(),
                        "isCurrent", c.id().equals(context.conversationId())
                ))
                .toList();
        return ToolExecutionResult.verifiedSuccess(
                "Found %d recent conversation(s).".formatted(rows.size()),
                Map.of("conversations", rows)
        );
    }
}
