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
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Explicitly saves a user-requested long-term memory (never secrets or passwords).
 */
@Component
public class SaveMemoryTool implements AgentTool {

    private final MemoryService memoryService;

    public SaveMemoryTool(MemoryService memoryService) {
        this.memoryService = memoryService;
    }

    @Override
    public String name() {
        return "save_memory";
    }

    @Override
    public String description() {
        return "Save a long-term memory ONLY when the user explicitly asks to remember or save a fact/preference/note. Never store passwords, API keys, or secrets.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "content", Map.of("type", "string", "description", "Concise factual statement to remember."),
                        "category", Map.of(
                                "type", "string",
                                "description", "One of PREFERENCE, PROFILE, CONTACT, FACT, TASK_NOTE, GENERAL."
                        )
                ),
                "required", List.of("content")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String content = arguments != null && arguments.get("content") != null
                ? String.valueOf(arguments.get("content")).trim()
                : "";
        if (content.isBlank()) {
            return ToolExecutionResult.failed("Memory content is required.");
        }
        MemoryCategory category = parseCategory(arguments.get("category"));
        try {
            MemoryResponse saved = memoryService.createMemory(new CreateMemoryRequest(
                    Memory.DEFAULT_OWNER_KEY,
                    category,
                    content,
                    MemorySourceType.EXPLICIT_USER,
                    context.conversationId(),
                    context.deviceUid()
            ));
            return ToolExecutionResult.verifiedSuccess(
                    "Saved memory #%d (%s): %s".formatted(saved.id(), saved.category(), saved.content()),
                    Map.of("id", saved.id(), "category", saved.category().name(), "content", saved.content())
            );
        } catch (IllegalArgumentException ex) {
            return ToolExecutionResult.failed(ex.getMessage());
        }
    }

    static MemoryCategory parseCategory(Object raw) {
        if (raw == null) {
            return MemoryCategory.GENERAL;
        }
        try {
            return MemoryCategory.valueOf(String.valueOf(raw).trim().toUpperCase(Locale.ROOT));
        } catch (IllegalArgumentException ex) {
            return MemoryCategory.GENERAL;
        }
    }
}
