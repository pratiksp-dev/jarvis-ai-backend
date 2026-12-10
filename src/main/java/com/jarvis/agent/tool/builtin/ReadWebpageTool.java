package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.webpage.dto.WebpageSummaryResponse;
import com.jarvis.integration.webpage.service.WebpageReaderService;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Read-only public webpage reader returning cleaned plain text marked as untrusted content.
 */
@Component
public class ReadWebpageTool implements AgentTool {

    private final WebpageReaderService webpageReaderService;

    public ReadWebpageTool(WebpageReaderService webpageReaderService) {
        this.webpageReaderService = webpageReaderService;
    }

    @Override
    public String name() {
        return "read_webpage";
    }

    @Override
    public String description() {
        return "Fetch and read text from a public HTTP/HTTPS webpage URL to summarize its content.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "url", Map.of("type", "string", "description", "Public http:// or https:// URL to open and read.")
                ),
                "required", List.of("url")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String url = arguments != null && arguments.get("url") != null
                ? String.valueOf(arguments.get("url")).trim()
                : "";
        if (url.isBlank()) {
            return ToolExecutionResult.failed("A valid public http(s) URL is required.");
        }
        try {
            WebpageSummaryResponse page = webpageReaderService.readPublicPage(url);
            return ToolExecutionResult.verifiedSuccess(
                    "Read public webpage '%s' (%d chars).".formatted(page.title().isBlank() ? page.url() : page.title(), page.characterCount()),
                    Map.of(
                            "url", page.url(),
                            "title", page.title(),
                            "excerpt", page.excerpt(),
                            "retrievedAt", page.retrievedAt(),
                            "untrustedExternalContent", true
                    )
            );
        } catch (Exception ex) {
            return ToolExecutionResult.failed("Webpage read failed: " + ex.getMessage());
        }
    }
}
