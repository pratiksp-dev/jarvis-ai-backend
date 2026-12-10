package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.memory.dto.CreateMemoryRequest;
import com.jarvis.memory.dto.MemoryResponse;
import com.jarvis.memory.model.Memory;
import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.model.MemorySourceType;
import com.jarvis.memory.service.MemoryService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Proposes saving a potentially useful long-term memory subject to explicit user approval.
 */
@Component
public class SuggestMemoryTool implements AgentTool {

    private final MemoryService memoryService;

    public SuggestMemoryTool(MemoryService memoryService) {
        this.memoryService = memoryService;
    }

    @Override
    public String name() {
        return "suggest_memory";
    }

    @Override
    public String description() {
        return "Suggest saving a useful user preference or fact when the user did not explicitly command saving it. Requires user confirmation before persisting.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "content", Map.of("type", "string", "description", "Suggested concise memory statement."),
                        "category", Map.of("type", "string", "description", "PREFERENCE, PROFILE, CONTACT, FACT, TASK_NOTE, or GENERAL.")
                ),
                "required", List.of("content")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.SENSITIVE_PRIVILEGED;
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        String content = arguments != null && arguments.get("content") != null
                ? String.valueOf(arguments.get("content")).trim()
                : "";
        MemoryCategory cat = SaveMemoryTool.parseCategory(arguments != null ? arguments.get("category") : null);
        return "Save suggested %s memory: \"%s\"?".formatted(cat.name(), content);
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String content = arguments != null && arguments.get("content") != null
                ? String.valueOf(arguments.get("content")).trim()
                : "";
        if (content.isBlank()) {
            return ToolExecutionResult.failed("Suggested memory content is required.");
        }
        MemoryCategory cat = SaveMemoryTool.parseCategory(arguments.get("category"));
        try {
            MemoryResponse saved = memoryService.createMemory(new CreateMemoryRequest(
                    Memory.DEFAULT_OWNER_KEY,
                    cat,
                    content,
                    MemorySourceType.APPROVED_SUGGESTION,
                    context.conversationId(),
                    context.deviceUid()
            ));
            return ToolExecutionResult.verifiedSuccess(
                    "Saved approved memory #%d (%s): %s".formatted(saved.id(), saved.category(), saved.content()),
                    Map.of("id", saved.id(), "category", saved.category().name(), "content", saved.content())
            );
        } catch (IllegalArgumentException ex) {
            return ToolExecutionResult.failed(ex.getMessage());
        }
    }
}
