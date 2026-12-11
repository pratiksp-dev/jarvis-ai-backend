package com.jarvis.agent.tool.builtin;

import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.springframework.stereotype.Component;

/**
 * Action-only website-aware navigation and in-site search tool.
 * Opens the target website directly and submits queries through that site's own native search input
 * without capturing screenshots, running OCR, or reading result contents.
 */
@Component
public class BrowserSiteSearchTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;
    private final BrowserUrlResolver browserUrlResolver;

    public BrowserSiteSearchTool(
            WindowsAgentClient windowsAgentClient,
            BrowserUrlResolver browserUrlResolver
    ) {
        this.windowsAgentClient = windowsAgentClient;
        this.browserUrlResolver = browserUrlResolver;
    }

    @Override
    public String name() {
        return "browser_search_site";
    }

    @Override
    public String description() {
        return "Action-only: open a specific website (e.g. youtube, amazon, github, wikipedia, reddit, google, or 'current' for the open site) and optionally search INSIDE that site using its native search bar without playing or reading results. Do NOT use this when the user asks to PLAY a song or video (use browser_media_control action='play' instead).";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "site", Map.of("type", "string", "description", "Target website name or URL (e.g. 'youtube', 'github', 'amazon', 'wikipedia', 'reddit', 'google', or 'current' for active tab)."),
                        "query", Map.of("type", "string", "description", "Optional search text to enter in that site's own search box. Leave empty to open homepage only.")
                ),
                "required", List.of("site")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String site = WindowsAgentToolSupport.stringArg(arguments, "site");
        if (site.isBlank()) {
            return ToolExecutionResult.failed("Target site is required (e.g. 'youtube', 'amazon', 'github', or 'current').");
        }
        String query = WindowsAgentToolSupport.stringArg(arguments, "query");

        if (!windowsAgentClient.isReachable()) {
            try {
                BrowserUrlResolver.ResolvedSiteTarget target = browserUrlResolver.resolveSiteTarget(site, query);
                String summary = query.isBlank()
                        ? "Opened " + target.displayName() + " (" + target.url() + ") in your browser."
                        : "Opened " + target.displayName() + " search for '" + query + "' (" + target.url() + ") in your browser.";
                return WindowsAgentToolSupport.clientOpenUrlResult(
                        summary,
                        target.url(),
                        "Open " + target.displayName(),
                        Map.of(
                                "action", "browser_search_site",
                                "site", target.displayName(),
                                "query", query,
                                "searchBoxSubmitted", !query.isBlank()
                        )
                );
            } catch (IllegalArgumentException ex) {
                return ToolExecutionResult.failed(ex.getMessage());
            }
        }

        Map<String, Object> params = new LinkedHashMap<>();
        params.put("site", site);
        if (!query.isBlank()) {
            params.put("query", query);
        }

        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                "browser_search_site",
                params,
                res -> {
                    String finalUrl = String.valueOf(res.getOrDefault("url", site));
                    boolean submitted = Boolean.TRUE.equals(res.get("searchBoxSubmitted"));
                    if (submitted) {
                        return "Navigated to " + res.getOrDefault("site", site)
                                + ", searched for '" + query + "' using its native search bar (" + finalUrl
                                + "), and left results visible without reading the page.";
                    }
                    return "Opened " + finalUrl + " directly without screen inspection.";
                }
        );
    }
}
