package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.memory.dto.MemoryResponse;
import com.jarvis.memory.dto.UpdateMemoryRequest;
import com.jarvis.memory.model.Memory;
import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.service.MemoryService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Updates an existing saved long-term memory by ID.
 */
@Component
public class UpdateMemoryTool implements AgentTool {

    private final MemoryService memoryService;

    public UpdateMemoryTool(MemoryService memoryService) {
        this.memoryService = memoryService;
    }

    @Override
    public String name() {
        return "update_memory";
    }

    @Override
    public String description() {
        return "Update the text or category of an existing saved memory using its numeric memoryId.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "memoryId", Map.of("type", "integer", "description", "Numeric ID of the memory to update."),
                        "content", Map.of("type", "string", "description", "Updated memory text."),
                        "category", Map.of("type", "string", "description", "Optional updated category.")
                ),
                "required", List.of("memoryId", "content")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        Long memoryId = DeleteMemoryTool.parseLongId(arguments != null ? arguments.get("memoryId") : null);
        String content = arguments != null && arguments.get("content") != null
                ? String.valueOf(arguments.get("content")).trim()
                : "";
        if (memoryId == null || content.isBlank()) {
            return ToolExecutionResult.failed("Both memoryId and updated content are required.");
        }
        MemoryCategory cat = (arguments.get("category") != null && !String.valueOf(arguments.get("category")).isBlank())
                ? SaveMemoryTool.parseCategory(arguments.get("category"))
                : null;
        try {
            MemoryResponse updated = memoryService.updateMemory(
                    memoryId,
                    new UpdateMemoryRequest(Memory.DEFAULT_OWNER_KEY, cat, content)
            );
            return ToolExecutionResult.verifiedSuccess(
                    "Updated memory #%d: %s".formatted(updated.id(), updated.content()),
                    Map.of("id", updated.id(), "category", updated.category().name(), "content", updated.content())
            );
        } catch (Exception ex) {
            return ToolExecutionResult.failed(ex.getMessage());
        }
    }
}
