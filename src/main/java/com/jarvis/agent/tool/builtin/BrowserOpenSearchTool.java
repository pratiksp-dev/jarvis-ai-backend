package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Action-only browser tool that opens a visible browser tab with search results or a URL
 * without capturing screenshots, running OCR, or reading page contents.
 */
@Component
public class BrowserOpenSearchTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;
    private final BrowserUrlResolver browserUrlResolver;

    public BrowserOpenSearchTool(
            WindowsAgentClient windowsAgentClient,
            BrowserUrlResolver browserUrlResolver
    ) {
        this.windowsAgentClient = windowsAgentClient;
        this.browserUrlResolver = browserUrlResolver;
    }

    @Override
    public String name() {
        return "browser_open_search";
    }

    @Override
    public String description() {
        return "Action-only: general Google web search using Google's native search input (when NO specific site is named) or direct URL open via 'url'. For searching INSIDE YouTube, Amazon, GitHub, Wikipedia, or another named site, always use browser_search_site instead.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "query", Map.of("type", "string", "description", "Plain-text general Google search phrase (never a URL)."),
                        "url", Map.of("type", "string", "description", "Direct http/https URL or domain to open cleanly without searching.")
                )
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String url = WindowsAgentToolSupport.stringArg(arguments, "url");
        String query = WindowsAgentToolSupport.stringArg(arguments, "query");

        if (!url.isBlank()) {
            String normalizedUrl;
            try {
                normalizedUrl = browserUrlResolver.sanitizeHttpUrl(url);
            } catch (IllegalArgumentException ex) {
                return ToolExecutionResult.failed(ex.getMessage());
            }
            if (!windowsAgentClient.isReachable()) {
                return WindowsAgentToolSupport.clientOpenUrlResult(
                        "Prepared direct link to open " + normalizedUrl + " in your browser.",
                        normalizedUrl,
                        "Open Link",
                        Map.of("action", "browser_open_url")
                );
            }
            return WindowsAgentToolSupport.invokeAgent(
                    windowsAgentClient,
                    "browser_open_url",
                    Map.of("url", normalizedUrl),
                    res -> "Opened " + res.getOrDefault("url", normalizedUrl) + " in a browser tab without screen inspection."
            );
        }
        if (query.isBlank()) {
            return ToolExecutionResult.failed("Either query or url is required.");
        }
        if (query.matches("(?i)^(?:https?://|www\\.|[a-z0-9-]+(?:\\.[a-z0-9-]+)+(?:[/?#:]|$)).*")) {
            String directUrl;
            try {
                directUrl = browserUrlResolver.sanitizeHttpUrl(query);
            } catch (IllegalArgumentException ex) {
                return ToolExecutionResult.failed(ex.getMessage());
            }
            if (!windowsAgentClient.isReachable()) {
                return WindowsAgentToolSupport.clientOpenUrlResult(
                        "Prepared direct link to open " + directUrl + " in your browser.",
                        directUrl,
                        "Open Link",
                        Map.of("action", "browser_open_url")
                );
            }
            return WindowsAgentToolSupport.invokeAgent(
                    windowsAgentClient,
                    "browser_open_url",
                    Map.of("url", directUrl),
                    res -> "Opened " + res.getOrDefault("url", directUrl) + " directly in a browser tab without screen inspection."
            );
        }
        if (!windowsAgentClient.isReachable()) {
            String googleUrl = browserUrlResolver.buildGoogleSearchUrl(query);
            return WindowsAgentToolSupport.clientOpenUrlResult(
                    "Opened Google search results for '" + query + "' (" + googleUrl + ") in your browser.",
                    googleUrl,
                    "Open Google Search",
                    Map.of("action", "browser_open_search", "query", query)
            );
        }
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                "browser_open_search",
                Map.of("query", query),
                res -> "Opened Google search results for '" + query + "' (" + res.getOrDefault("url", "https://www.google.com")
                        + ") without reading results or capturing the screen."
        );
    }
}
