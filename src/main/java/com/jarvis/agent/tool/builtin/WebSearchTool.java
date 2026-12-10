package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.search.dto.WebSearchResponse;
import com.jarvis.integration.search.service.WebSearchService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Read-only web search tool returning live search snippets and source URLs via {@link WebSearchService}.
 */
@Component
public class WebSearchTool implements AgentTool {

    private final WebSearchService webSearchService;

    public WebSearchTool(WebSearchService webSearchService) {
        this.webSearchService = webSearchService;
    }

    @Override
    public String name() {
        return "web_search";
    }

    @Override
    public String description() {
        return "Search public web, knowledge bases, and recent web topics for current information with source URLs.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string", "description", "Search query in English or relevant keywords."),
                        "maxResults", Map.of("type", "integer", "description", "Optional maximum results between 1 and 10 (default 5).")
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
        String query = arguments != null && arguments.get("query") != null
                ? String.valueOf(arguments.get("query")).trim()
                : "";
        if (query.isBlank()) {
            return ToolExecutionResult.failed("Search query is required.");
        }
        int maxResults = 5;
        if (arguments.get("maxResults") instanceof Number n) {
            maxResults = n.intValue();
        }
        try {
            WebSearchResponse res = webSearchService.search(query, maxResults);
            if (res.results().isEmpty()) {
                return ToolExecutionResult.verifiedSuccess(
                        "No live search results found for '%s'.".formatted(query),
                        Map.of("query", res.query(), "results", List.of(), "untrustedExternalContent", true)
                );
            }
            return ToolExecutionResult.verifiedSuccess(
                    "Retrieved %d result(s) for '%s' (%s)."
                            .formatted(res.results().size(), res.query(), String.join(", ", res.providersUsed())),
                    Map.of(
                            "query", res.query(),
                            "providersUsed", res.providersUsed(),
                            "retrievedAt", res.retrievedAt(),
                            "untrustedExternalContent", true,
                            "results", res.results()
                    )
            );
        } catch (Exception ex) {
            return ToolExecutionResult.failed("Web search failed: " + ex.getMessage());
        }
    }
}
