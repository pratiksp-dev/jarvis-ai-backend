package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.memory.dto.MemoryResponse;
import com.jarvis.memory.model.Memory;
import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.service.MemoryService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Searches and lists saved long-term memories for the current owner.
 */
@Component
public class RecallMemoriesTool implements AgentTool {

    private final MemoryService memoryService;

    public RecallMemoriesTool(MemoryService memoryService) {
        this.memoryService = memoryService;
    }

    @Override
    public String name() {
        return "recall_memories";
    }

    @Override
    public String description() {
        return "Search or list saved long-term memories by optional keyword query or category.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string", "description", "Optional keyword to filter memories."),
                        "category", Map.of("type", "string", "description", "Optional category filter.")
                )
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String query = arguments != null && arguments.get("query") != null
                ? String.valueOf(arguments.get("query")).trim()
                : null;
        MemoryCategory cat = (arguments != null && arguments.get("category") != null
                && !String.valueOf(arguments.get("category")).isBlank())
                ? SaveMemoryTool.parseCategory(arguments.get("category"))
                : null;

        List<MemoryResponse> list = memoryService.listMemories(Memory.DEFAULT_OWNER_KEY, cat, query);
        List<Map<String, Object>> items = list.stream()
                .map(m -> Map.<String, Object>of(
                        "id", m.id(),
                        "category", m.category().name(),
                        "content", m.content(),
                        "sourceType", m.sourceType().name(),
                        "updatedAt", String.valueOf(m.updatedAt())
                ))
                .toList();

        return ToolExecutionResult.verifiedSuccess(
                "Found %d saved memory item(s).".formatted(items.size()),
                Map.of("memories", items)
        );
    }
}
