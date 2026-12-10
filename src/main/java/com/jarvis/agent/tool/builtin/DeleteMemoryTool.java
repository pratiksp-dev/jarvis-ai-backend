package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.memory.model.Memory;
import com.jarvis.memory.repository.MemoryRepository;
import com.jarvis.memory.service.MemoryService;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import org.springframework.stereotype.Component;

/**
 * Approval-gated permanent deletion of a stored long-term memory.
 */
@Component
public class DeleteMemoryTool implements AgentTool {

    private final MemoryService memoryService;
    private final MemoryRepository memoryRepository;

    public DeleteMemoryTool(MemoryService memoryService, MemoryRepository memoryRepository) {
        this.memoryService = memoryService;
        this.memoryRepository = memoryRepository;
    }

    @Override
    public String name() {
        return "delete_memory";
    }

    @Override
    public String description() {
        return "Permanently delete a saved memory by numeric memoryId. Requires explicit user confirmation.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "memoryId", Map.of("type", "integer", "description", "Numeric ID of the memory to delete.")
                ),
                "required", List.of("memoryId")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.SENSITIVE_PRIVILEGED;
    }

    @Override
    public String summarizeForApproval(Map<String, Object> arguments) {
        Long id = parseLongId(arguments != null ? arguments.get("memoryId") : null);
        if (id == null) {
            return "Permanently delete memory (invalid ID)";
        }
        Optional<Memory> existing = memoryRepository.findByIdAndOwnerKey(id, Memory.DEFAULT_OWNER_KEY);
        String preview = existing.map(Memory::getContent).orElse("Unknown entry");
        return "Permanently delete memory #%d (\"%s\")?".formatted(id, preview);
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        Long id = parseLongId(arguments != null ? arguments.get("memoryId") : null);
        if (id == null) {
            return ToolExecutionResult.failed("Valid numeric memoryId is required.");
        }
        memoryService.deleteMemory(id, Memory.DEFAULT_OWNER_KEY);
        if (memoryRepository.existsById(id)) {
            return ToolExecutionResult.failed("Verification failed: memory #" + id + " still exists.");
        }
        return ToolExecutionResult.verifiedSuccess(
                "Memory #%d was permanently deleted and verified removed.".formatted(id),
                Map.of("deletedMemoryId", id, "verifiedRemoved", true)
        );
    }

    static Long parseLongId(Object raw) {
        if (raw == null) return null;
        if (raw instanceof Number n) return n.longValue();
        try {
            return Long.parseLong(String.valueOf(raw).trim());
        } catch (NumberFormatException ex) {
            return null;
        }
    }
}
