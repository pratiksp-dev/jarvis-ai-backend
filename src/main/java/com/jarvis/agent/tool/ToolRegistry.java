package com.jarvis.agent.tool;

import com.jarvis.agent.dto.ToolDescriptorResponse;
import com.jarvis.ai.model.ToolDefinition;
import java.util.Collection;
import java.util.Collections;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Function;
import java.util.stream.Collectors;
import org.springframework.stereotype.Component;

/**
 * Central registry discovering all {@link AgentTool} beans for AI declarations and capability discovery.
 */
@Component
public class ToolRegistry {

    private final Map<String, AgentTool> toolsByName;

    public ToolRegistry(List<AgentTool> tools) {
        this.toolsByName = tools.stream()
                .collect(Collectors.toUnmodifiableMap(AgentTool::name, Function.identity()));
    }

    public Optional<AgentTool> find(String name) {
        if (name == null || name.isBlank()) {
            return Optional.empty();
        }
        return Optional.ofNullable(toolsByName.get(name.trim()));
    }

    public Collection<AgentTool> all() {
        return Collections.unmodifiableCollection(toolsByName.values());
    }

    public List<ToolDefinition> getToolDefinitions() {
        return toolsByName.values().stream()
                .map(t -> new ToolDefinition(t.name(), t.description(), t.parametersSchema()))
                .toList();
    }

    public List<ToolDescriptorResponse> listDescriptors() {
        return toolsByName.values().stream()
                .map(t -> new ToolDescriptorResponse(
                        t.name(),
                        t.description(),
                        t.riskLevel(),
                        t.riskLevel().requiresApproval(),
                        t.parametersSchema()
                ))
                .toList();
    }
}
