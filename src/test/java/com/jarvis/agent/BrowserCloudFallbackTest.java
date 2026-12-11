package com.jarvis.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.agent.tool.builtin.BrowserMediaControlTool;
import com.jarvis.agent.tool.builtin.BrowserOpenSearchTool;
import com.jarvis.agent.tool.builtin.BrowserSiteSearchTool;
import com.jarvis.agent.tool.builtin.BrowserUrlResolver;
import com.jarvis.agent.tool.builtin.DesktopLaunchAppTool;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.MediaType;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class BrowserCloudFallbackTest {

    private final ToolContext ctx = new ToolContext(1L, 1L, "web-node-1", null, null, null, null);

    @Test
    void cloudBrowserToolsEmitClientOpenUrlActionsWhenDesktopAgentDisabled() {
        RestClient.Builder builder = RestClient.builder();
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();
        BrowserUrlResolver resolver = new BrowserUrlResolver(builder.build());

        WindowsAgentClient disabledAgent = mock(WindowsAgentClient.class);
        when(disabledAgent.isReachable()).thenReturn(false);

        BrowserOpenSearchTool openSearchTool = new BrowserOpenSearchTool(disabledAgent, resolver);
        BrowserSiteSearchTool siteSearchTool = new BrowserSiteSearchTool(disabledAgent, resolver);
        BrowserMediaControlTool mediaControlTool = new BrowserMediaControlTool(disabledAgent, resolver);
        DesktopLaunchAppTool launchAppTool = new DesktopLaunchAppTool(disabledAgent, resolver);

        ToolExecutionResult googleSearch = openSearchTool.execute(ctx, Map.of("query", "Spring Boot tutorials"));
        assertThat(googleSearch.success()).isTrue();
        assertThat(googleSearch.data()).containsEntry("mode", "browser_client_fallback");
        assertThat(extractClientAction(googleSearch))
                .containsEntry("type", "OPEN_URL")
                .containsEntry("url", "https://www.google.com/search?q=Spring+Boot+tutorials");

        ToolExecutionResult blockedScheme = openSearchTool.execute(ctx, Map.of("url", "javascript:alert(1)"));
        assertThat(blockedScheme.success()).isFalse();

        ToolExecutionResult githubSearch = siteSearchTool.execute(ctx, Map.of("site", "github", "query", "spring boot"));
        assertThat(githubSearch.success()).isTrue();
        assertThat(extractClientAction(githubSearch))
                .containsEntry("type", "OPEN_URL")
                .containsEntry("url", "https://github.com/search?q=spring+boot");

        server.expect(requestTo("https://www.youtube.com/results?search_query=Kesariya"))
                .andRespond(withSuccess(
                        "<html><script>var ytInitialData={\"videoRenderer\":{\"videoId\":\"BddP6PYo2gs\"}};</script></html>",
                        MediaType.TEXT_HTML
                ));
        server.expect(requestTo("https://www.youtube.com/results?search_query=Arijit+Singh"))
                .andRespond(withServerError());

        ToolExecutionResult playRes = mediaControlTool.execute(ctx, Map.of("action", "play", "query", "Kesariya"));
        assertThat(playRes.success()).isTrue();
        assertThat(playRes.data()).containsEntry("directVideoResolved", true);
        assertThat(extractClientAction(playRes))
                .containsEntry("type", "OPEN_URL")
                .containsEntry("url", "https://www.youtube.com/watch?v=BddP6PYo2gs")
                .containsEntry("label", "Play on YouTube");

        ToolExecutionResult playFallback = mediaControlTool.execute(ctx, Map.of("action", "play", "query", "Arijit Singh"));
        assertThat(playFallback.success()).isTrue();
        assertThat(playFallback.data()).containsEntry("directVideoResolved", false);
        assertThat(extractClientAction(playFallback))
                .containsEntry("url", "https://www.youtube.com/results?search_query=Arijit+Singh");

        ToolExecutionResult pauseRes = mediaControlTool.execute(ctx, Map.of("action", "pause"));
        assertThat(pauseRes.success()).isFalse();

        ToolExecutionResult webTarget = launchAppTool.execute(ctx, Map.of("appName", "chrome", "target", "youtube.com"));
        assertThat(webTarget.success()).isTrue();
        assertThat(extractClientAction(webTarget))
                .containsEntry("url", "https://youtube.com");

        server.verify();
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> extractClientAction(ToolExecutionResult result) {
        return (Map<String, Object>) result.data().get("clientAction");
    }
}
