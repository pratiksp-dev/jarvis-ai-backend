package com.jarvis.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.agent.tool.builtin.BrowserMediaControlTool;
import com.jarvis.agent.tool.builtin.BrowserOpenSearchTool;
import com.jarvis.agent.tool.builtin.BrowserSiteSearchTool;
import com.jarvis.agent.tool.builtin.DesktopLaunchAppTool;
import com.jarvis.agent.tool.builtin.DiscoverAppsTool;
import com.jarvis.agent.tool.builtin.PrivilegedSystemTool;
import com.jarvis.agent.tool.builtin.ReadScreenTool;
import com.jarvis.agent.tool.builtin.ShareSendTool;
import com.jarvis.agent.tool.builtin.SystemSettingsTool;
import com.jarvis.ai.model.AIImageAttachment;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.model.ToolCall;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.ai.provider.GeminiAIProvider;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.config.AppProperties.AiProperties;
import com.jarvis.common.config.AppProperties.AiProperties.GeminiProperties;
import com.jarvis.common.config.AppProperties.CorsProperties;
import com.jarvis.common.config.AppProperties.SecurityProperties;
import com.jarvis.integration.desktop.service.WindowsAgentClient;
import java.util.List;
import java.util.Map;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.atomic.AtomicBoolean;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Primary;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;
import org.springframework.web.client.RestClient;

@SpringBootTest(properties = "app.ai.primary-provider=desktop-test-stub")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class DesktopAgentAndVisionToolsTest {

    @TestConfiguration
    static class StubDesktopConfig {

        @Bean
        @Primary
        FakeWindowsAgentClient fakeWindowsAgentClient() {
            return new FakeWindowsAgentClient();
        }

        @Bean
        AIProvider desktopTestStubProvider() {
            return new AIProvider() {
                @Override
                public String providerId() {
                    return "desktop-test-stub";
                }

                @Override
                public boolean isConfigured() {
                    return true;
                }

                @Override
                public AIResponse generateReply(AIRequest request) {
                    if (request.attachments() != null && !request.attachments().isEmpty()) {
                        return new AIResponse("Build failed at line 14 in App.jsx.", providerId(), 20, 30);
                    }
                    String prompt = request.userMessage() != null ? request.userMessage() : "";
                    if (prompt.contains("DELETE_FILE:")) {
                        String path = prompt.substring(prompt.indexOf("DELETE_FILE:") + "DELETE_FILE:".length()).trim();
                        return new AIResponse(
                                "",
                                providerId(),
                                12,
                                15,
                                List.of(new ToolCall("call-del", "delete_desktop_file", Map.of("targetPath", path)))
                        );
                    }
                    if (prompt.contains("Search for Java jobs")) {
                        return new AIResponse(
                                "",
                                providerId(),
                                12,
                                15,
                                List.of(new ToolCall("call-search", "browser_open_search", Map.of("query", "Java jobs")))
                        );
                    }
                    if (prompt.isEmpty() && !request.history().isEmpty()) {
                        return new AIResponse("Opened search tab for Java jobs without reading screen.", providerId(), 14, 18);
                    }
                    return new AIResponse("Ready.", providerId(), 5, 5);
                }
            };
        }
    }

    static class FakeWindowsAgentClient implements WindowsAgentClient {
        private final AtomicBoolean screenInspecting = new AtomicBoolean(false);
        final List<String> invokedActions = new CopyOnWriteArrayList<>();
        final AtomicBoolean inspectingWasTrueDuringReadScreen = new AtomicBoolean(false);

        @Override
        public Map<String, Object> invoke(String action, Map<String, Object> params) {
            invokedActions.add(action);
            if ("read_screen".equals(action)) {
                inspectingWasTrueDuringReadScreen.set(screenInspecting.get());
                return Map.of("mimeType", "image/png", "imageBase64", "ZmFrZS1wbmc=", "ephemeral", true);
            }
            if ("delete_file".equals(action)) {
                return Map.of("deletedPath", params.get("targetPath"), "verifiedRemoved", true);
            }
            if ("browser_open_search".equals(action)) {
                return Map.of("action", "browser_open_search", "query", params.get("query"), "tabOpened", true, "screenInspected", false);
            }
            return Map.of("ok", true);
        }

        @Override
        public boolean isReachable() {
            return true;
        }

        @Override
        public boolean isScreenInspecting() {
            return screenInspecting.get();
        }

        @Override
        public void setScreenInspecting(boolean inspecting) {
            screenInspecting.set(inspecting);
        }

        void reset() {
            invokedActions.clear();
            inspectingWasTrueDuringReadScreen.set(false);
            screenInspecting.set(false);
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private FakeWindowsAgentClient fakeAgentClient;

    @Autowired
    private ReadScreenTool readScreenTool;

    @Autowired
    private DesktopLaunchAppTool desktopLaunchAppTool;

    @Autowired
    private DiscoverAppsTool discoverAppsTool;

    @Autowired
    private BrowserOpenSearchTool browserOpenSearchTool;

    @Autowired
    private BrowserSiteSearchTool browserSiteSearchTool;

    @Autowired
    private BrowserMediaControlTool browserMediaControlTool;

    @Autowired
    private SystemSettingsTool systemSettingsTool;

    @Autowired
    private PrivilegedSystemTool privilegedSystemTool;

    @Autowired
    private ShareSendTool shareSendTool;

    @BeforeEach
    void setup() {
        fakeAgentClient.reset();
    }

    @Test
    void geminiSerializesInlineImageAttachmentsForVision() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        AppProperties props = new AppProperties(
                new AiProperties("gemini", 12, new GeminiProperties("key", "https://generativelanguage.googleapis.com", "gemini-flash-lite-latest", 5000)),
                new SecurityProperties(false),
                new CorsProperties(List.of("*"))
        );
        GeminiAIProvider provider = new GeminiAIProvider(builder, props);

        String responseJson = """
                {
                  "candidates": [{ "content": { "parts": [{ "text": "Error on line 42." }] } }],
                  "usageMetadata": { "totalTokenCount": 31 }
                }
                """;
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.contents[0].parts[0].text").value("Read error"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.contents[0].parts[1].inlineData.mimeType").value("image/png"))
                .andExpect(org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath("$.contents[0].parts[1].inlineData.data").value("ZmFrZS1wbmc="))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        AIResponse resp = provider.generateReply(new AIRequest(
                "Inspect screen",
                List.of(),
                "Read error",
                List.of(),
                List.of(new AIImageAttachment("image/png", "ZmFrZS1wbmc="))
        ));
        assertThat(resp.content()).isEqualTo("Error on line 42.");
        server.verify();
    }

    @Test
    void readScreenToolIsEphemeralDisclosesGeminiVisionAndResetsInspectingFlag() {
        ToolExecutionResult res = readScreenTool.execute(
                new ToolContext(1L, 1L, "node-1", null, null, null, null),
                Map.of("question", "What error is shown in VS Code?")
        );

        assertThat(res.success()).isTrue();
        assertThat(fakeAgentClient.inspectingWasTrueDuringReadScreen.get()).isTrue();
        assertThat(fakeAgentClient.isScreenInspecting()).isFalse();
        assertThat(res.summary()).contains("Build failed at line 14 in App.jsx.").contains("Gemini Vision");
        assertThat(res.data())
                .containsEntry("ephemeral", true)
                .containsEntry("savedToDisk", false)
                .doesNotContainKey("imageBase64");
    }

    @Test
    void toolRegistryAndAgentStatusExposeFm3Capabilities() throws Exception {
        mockMvc.perform(get("/api/v1/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("find_desktop_files")))
                .andExpect(jsonPath("$[*].name", hasItem("manage_desktop_zip")))
                .andExpect(jsonPath("$[*].name", hasItem("delete_desktop_file")))
                .andExpect(jsonPath("$[*].name", hasItem("discover_installed_apps")))
                .andExpect(jsonPath("$[*].name", hasItem("launch_desktop_app")))
                .andExpect(jsonPath("$[*].name", hasItem("get_desktop_resources")))
                .andExpect(jsonPath("$[*].name", hasItem("browser_open_search")))
                .andExpect(jsonPath("$[*].name", hasItem("browser_search_site")))
                .andExpect(jsonPath("$[*].name", hasItem("browser_media_control")))
                .andExpect(jsonPath("$[*].name", hasItem("system_settings_action")))
                .andExpect(jsonPath("$[*].name", hasItem("privileged_system_action")))
                .andExpect(jsonPath("$[*].name", hasItem("inspect_open_browser_tab")))
                .andExpect(jsonPath("$[*].name", hasItem("read_screen")));

        mockMvc.perform(get("/api/v1/agent/status"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.agentReachable").value(true))
                .andExpect(jsonPath("$.screenInspecting").value(false))
                .andExpect(jsonPath("$.loopbackOnly").value(true));
    }

    @Test
    void browserSearchActionDoesNotTriggerScreenCaptureAndDeleteRequiresApproval() throws Exception {
        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "message": "Search for Java jobs", "deviceUid": "win-test-1" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskStatus").value("COMPLETED"));

        assertThat(fakeAgentClient.invokedActions).contains("browser_open_search");
        assertThat(fakeAgentClient.invokedActions).doesNotContain("read_screen", "inspect_open_browser_tab");
        assertThat(fakeAgentClient.isScreenInspecting()).isFalse();

        MvcResult chatRes = mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "message": "DELETE_FILE: C:\\\\Users\\\\Test\\\\Desktop\\\\temp.txt", "deviceUid": "win-test-1" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskStatus").value("AWAITING_APPROVAL"))
                .andExpect(jsonPath("$.pendingApproval.toolName").value("delete_desktop_file"))
                .andReturn();

        assertThat(fakeAgentClient.invokedActions).doesNotContain("delete_file");

        JsonNode body = objectMapper.readTree(chatRes.getResponse().getContentAsString());
        long approvalId = body.path("pendingApproval").path("id").asLong();

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        assertThat(fakeAgentClient.invokedActions).contains("delete_file");
    }

    @Test
    void websiteTargetsPassedToLaunchAppOrSearchRouteToNormalizedBrowserUrl() {
        ToolContext ctx = new ToolContext(1L, 1L, "node-1", null, null, null, null);

        ToolExecutionResult redirected = desktopLaunchAppTool.execute(
                ctx,
                Map.of("appName", "chrome", "target", "youtube.com")
        );
        assertThat(redirected.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("browser_open_url");
        assertThat(fakeAgentClient.invokedActions).doesNotContain("launch_app");

        fakeAgentClient.reset();
        ToolExecutionResult directDomain = browserOpenSearchTool.execute(ctx, Map.of("query", "youtube.com"));
        assertThat(directDomain.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("browser_open_url");
        assertThat(fakeAgentClient.invokedActions).doesNotContain("browser_open_search");

        fakeAgentClient.reset();
        ToolExecutionResult fullUrlInSearch = browserOpenSearchTool.execute(
                ctx,
                Map.of("query", "https://www.youtube.com/results?search_query=Arijit+Singh+songs")
        );
        assertThat(fullUrlInSearch.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("browser_open_url");
        assertThat(fakeAgentClient.invokedActions).doesNotContain("browser_open_search");

        fakeAgentClient.reset();
        ToolExecutionResult siteSearch = browserSiteSearchTool.execute(
                ctx,
                Map.of("site", "youtube", "query", "Arijit Singh songs")
        );
        assertThat(siteSearch.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("browser_search_site");

        fakeAgentClient.reset();
        ToolExecutionResult playRes = browserMediaControlTool.execute(
                ctx,
                Map.of("action", "play", "query", "Kesariya")
        );
        assertThat(playRes.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("browser_media_control");

        fakeAgentClient.reset();
        ToolExecutionResult btOpen = systemSettingsTool.execute(
                ctx,
                Map.of("action", "open_setting", "setting", "bluetooth")
        );
        assertThat(btOpen.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("system_settings_action");

        fakeAgentClient.reset();
        ToolExecutionResult btConnect = systemSettingsTool.execute(
                ctx,
                Map.of("action", "connect_bluetooth", "deviceName", "Portronics Dash 10")
        );
        assertThat(btConnect.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("system_settings_action");

        assertThat(privilegedSystemTool.riskLevel()).isEqualTo(ToolRiskLevel.SENSITIVE_PRIVILEGED);
        assertThat(privilegedSystemTool.summarizeForApproval(
                Map.of("action", "reconnect_bluetooth_device", "deviceName", "Portronics Dash 10")
        )).isEqualTo("Are you sure you want to connect to Portronics Dash 10?");

        assertThat(shareSendTool.riskLevel()).isEqualTo(ToolRiskLevel.EXTERNAL_COMMUNICATION);
        assertThat(shareSendTool.summarizeForApproval(
                Map.of("platform", "whatsapp", "channel", "whatsapp_app", "recipient", "Joseph", "filePath", "Downloads/signature.jpg", "fileAttached", true)
        )).isEqualTo("I've attached signature.jpg for Joseph on WhatsApp. Are you sure you want to send it?");

        fakeAgentClient.reset();
        ToolExecutionResult prepRes = shareSendTool.prepareForApproval(
                ctx,
                Map.of("platform", "whatsapp", "recipient", "Joseph", "filePath", "Downloads/signature.jpg")
        );
        assertThat(prepRes.success()).isTrue();
        assertThat(prepRes.data()).containsEntry("phase", "confirm_send");

        fakeAgentClient.reset();
        ToolExecutionResult shareRes = shareSendTool.execute(
                ctx,
                Map.of("platform", "whatsapp", "recipient", "Joseph", "filePath", "Downloads/signature.jpg", "message", "Here is my signature", "phase", "confirm_send")
        );
        assertThat(shareRes.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("send_file_or_message");

        fakeAgentClient.reset();
        ToolExecutionResult discoverRes = discoverAppsTool.execute(
                ctx,
                Map.of("query", "Antigravity", "refresh", true)
        );
        assertThat(discoverRes.success()).isTrue();
        assertThat(fakeAgentClient.invokedActions).contains("discover_apps");
    }
}
