package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.news.dto.NewsResponse;
import com.jarvis.integration.news.service.NewsService;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Retrieves current news headlines by category via {@link NewsService}.
 */
@Component
public class NewsTool implements AgentTool {

    private final NewsService newsService;

    public NewsTool(NewsService newsService) {
        this.newsService = newsService;
    }

    @Override
    public String name() {
        return "get_news";
    }

    @Override
    public String description() {
        return "Get latest live news headlines with sources and links. Optional category: TOP, INDIA, TECHNOLOGY, BUSINESS, SCIENCE, WORLD.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "category", Map.of("type", "string", "description", "Optional news category: TOP, INDIA, TECHNOLOGY, BUSINESS, SCIENCE, or WORLD."),
                        "limit", Map.of("type", "integer", "description", "Optional headline count between 1 and 10 (default 5).")
                )
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String category = arguments != null && arguments.get("category") != null
                ? String.valueOf(arguments.get("category")).trim()
                : "TOP";
        int limit = 5;
        if (arguments != null && arguments.get("limit") instanceof Number n) {
            limit = n.intValue();
        }
        try {
            NewsResponse news = newsService.getHeadlines(category, limit);
            return ToolExecutionResult.verifiedSuccess(
                    "Retrieved %d %s headline(s).".formatted(news.articles().size(), news.category()),
                    Map.of(
                            "category", news.category(),
                            "feedSource", news.feedSource(),
                            "retrievedAt", news.retrievedAt(),
                            "untrustedExternalContent", true,
                            "articles", news.articles()
                    )
            );
        } catch (Exception ex) {
            return ToolExecutionResult.failed("News lookup failed: " + ex.getMessage());
        }
    }
}
