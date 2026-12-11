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
 * Launches allowlisted Windows desktop applications (Chrome, Edge, VS Code, Notepad, Calculator, Explorer).
 */
@Component
public class DesktopLaunchAppTool implements AgentTool {

    private final WindowsAgentClient windowsAgentClient;
    private final BrowserUrlResolver browserUrlResolver;

    public DesktopLaunchAppTool(
            WindowsAgentClient windowsAgentClient,
            BrowserUrlResolver browserUrlResolver
    ) {
        this.windowsAgentClient = windowsAgentClient;
        this.browserUrlResolver = browserUrlResolver;
    }

    @Override
    public String name() {
        return "launch_desktop_app";
    }

    @Override
    public String description() {
        return "Launch ANY installed non-privileged Windows application automatically (discovered via Windows Start Menu Apps, plus quick aliases like antigravity, chrome, msedge, code, whatsapp, spotify, terminal, paint, snipping, notepad, calc, explorer, outlook, word, excel, powerpoint, winrar, discord, settings, bluetooth, wifi, sound, display). For websites like youtube.com or google.com, always use browser_search_site instead.";
    }

    @Override
    public Map<String, Object> parametersSchema() {
        return Map.of(
                "type", "object",
                "properties", Map.of(
                        "appName", Map.of("type", "string", "description", "Name of any installed Windows desktop/Store app (e.g. 'Antigravity', 'WhatsApp', 'Spotify', 'Chrome', 'VS Code', 'WinRAR', 'Calculator') or Settings page."),
                        "target", Map.of("type", "string", "description", "Optional safe local file or directory path inside personal folders (never a website URL).")
                ),
                "required", List.of("appName")
        );
    }

    @Override
    public ToolRiskLevel riskLevel() {
        return ToolRiskLevel.LOW_REVERSIBLE;
    }

    @Override
    public ToolExecutionResult execute(ToolContext context, Map<String, Object> arguments) {
        String appName = WindowsAgentToolSupport.stringArg(arguments, "appName");
        if (appName.isBlank()) {
            return ToolExecutionResult.failed("appName is required.");
        }
        String target = WindowsAgentToolSupport.stringArg(arguments, "target");
        if (!target.isBlank() && isLikelyWebTarget(target)) {
            String normalizedUrl;
            try {
                normalizedUrl = browserUrlResolver.sanitizeHttpUrl(target);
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
                    res -> "Opened " + res.getOrDefault("url", normalizedUrl) + " in browser tab."
            );
        }
        Map<String, Object> params = new LinkedHashMap<>();
        params.put("appName", appName);
        if (!target.isBlank()) {
            params.put("target", target);
        }
        return WindowsAgentToolSupport.invokeAgent(
                windowsAgentClient,
                "launch_app",
                params,
                res -> {
                    if (Boolean.TRUE.equals(res.get("ambiguous"))) {
                        Object msg = res.get("message");
                        return msg != null ? String.valueOf(msg) : "Multiple matching applications found; please clarify.";
                    }
                    Object launchedName = res.getOrDefault("appName", appName);
                    String verify = String.valueOf(res.getOrDefault("verificationStatus", ""));
                    if ("VERIFIED_WINDOW".equals(verify)) {
                        return "Launched " + launchedName + " (verified window running).";
                    }
                    if ("VERIFIED_PROCESS".equals(verify)) {
                        return "Launched " + launchedName + " (process verified running).";
                    }
                    return "Launched " + launchedName + ".";
                }
        );
    }

    private boolean isLikelyWebTarget(String target) {
        return target.matches("(?i)^(?:https?://|www\\.|[a-z0-9-]+\\.(?:com|org|net|io|in|dev|ai|co)(?:[/?#:]|$)).*");
    }
}
