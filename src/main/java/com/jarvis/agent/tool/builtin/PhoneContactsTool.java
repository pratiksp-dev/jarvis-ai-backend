package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Searches Android contacts by name, requesting Contacts permission only when needed.
 */
@Component
public class PhoneContactsTool implements AgentTool {

    private final WindowsAgentClient agentClient;

    public PhoneContactsTool(WindowsAgentClient agentClient) {
        this.agentClient = agentClient;
    }

    @Override
    public String name() {
        return "phone_search_contacts";
    }

    @Override
    public String description() {
        return "Search Android contacts by name on the paired phone. Requests READ_CONTACTS permission only when needed and returns matching candidates.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string", "description", "Contact name or partial name to search for.")
                ),
                "required", List.of("query")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String query = WindowsAgentToolSupport.stringArg(arguments, "query");
        if (query.isBlank()) {
            return ToolExecutionResult.failure("query is required to search contacts.");
        }
        return WindowsAgentToolSupport.invokeAgent(
                agentClient,
                context,
                "phone_search_contacts",
                Map.of("query", query),
                res -> res.get("message") != null
                        ? String.valueOf(res.get("message"))
                        : "Contact search completed."
        );
    }
}
