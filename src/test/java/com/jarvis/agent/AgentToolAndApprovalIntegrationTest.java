package com.jarvis.agent;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.model.ToolCall;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.conversation.repository.ConversationRepository;
import java.util.List;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.autoconfigure.web.servlet.AutoConfigureMockMvc;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.context.annotation.Bean;
import org.springframework.http.MediaType;
import org.springframework.test.context.ActiveProfiles;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.MvcResult;

@SpringBootTest(properties = "app.ai.primary-provider=agent-test-stub")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class AgentToolAndApprovalIntegrationTest {

    @TestConfiguration
    static class StubAgentAIConfig {
        @Bean
        AIProvider agentTestStubProvider() {
            return new AIProvider() {
                @Override
                public String providerId() {
                    return "agent-test-stub";
                }

                @Override
                public boolean isConfigured() {
                    return true;
                }

                @Override
                public AIResponse generateReply(AIRequest request) {
                    String prompt = request.userMessage() != null ? request.userMessage() : "";
                    if (prompt.startsWith("DELETE_CONV:")) {
                        long targetId = Long.parseLong(prompt.substring("DELETE_CONV:".length()).trim());
                        return new AIResponse(
                                "",
                                providerId(),
                                10,
                                20,
                                List.of(new ToolCall("c-del", "delete_conversation", Map.of("conversationId", targetId)))
                        );
                    }
                    if (prompt.contains("What time is it on my device")) {
                        return new AIResponse(
                                "",
                                providerId(),
                                10,
                                20,
                                List.of(new ToolCall("c-time", "get_device_time", Map.of()))
                        );
                    }
                    if (prompt.isEmpty() && !request.history().isEmpty()) {
                        return new AIResponse("Verified device time from tool execution.", providerId(), 15, 25);
                    }
                    return new AIResponse("Ready.", providerId(), 8, 10);
                }
            };
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private ConversationRepository conversationRepository;

    @Test
    void listsRegisteredToolsWithRiskPolicies() throws Exception {
        mockMvc.perform(get("/api/v1/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("get_weather")))
                .andExpect(jsonPath("$[*].name", hasItem("get_gold_price")))
                .andExpect(jsonPath("$[*].name", hasItem("get_device_time")))
                .andExpect(jsonPath("$[?(@.name=='delete_conversation')].approvalRequired", hasItem(true)));
    }

    @Test
    void autoExecutesLowRiskToolAndRecordsVerifiedAuditLog() throws Exception {
        MvcResult result = mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "message": "What time is it on my device",
                                  "localTime": "Thu, Dec 10, 2026, 01:15:00 AM",
                                  "timeZone": "Asia/Kolkata"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Verified device time from tool execution."))
                .andExpect(jsonPath("$.taskStatus").value("COMPLETED"))
                .andReturn();

        JsonNode json = objectMapper.readTree(result.getResponse().getContentAsString());
        long taskRunId = json.get("taskRunId").asLong();

        mockMvc.perform(get("/api/v1/tasks/{id}", taskRunId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("COMPLETED"))
                .andExpect(jsonPath("$.toolLogs.length()").value(1))
                .andExpect(jsonPath("$.toolLogs[0].toolName").value("get_device_time"))
                .andExpect(jsonPath("$.toolLogs[0].verified").value(true));
    }

    @Test
    void enforcesApprovalGateBeforeDeletingConversationAndPreventsDoubleDecision() throws Exception {
        MvcResult createdConv = mockMvc.perform(post("/api/v1/conversations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "title": "Temp Thread To Delete" }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        long targetConvId = objectMapper.readTree(createdConv.getResponse().getContentAsString()).get("id").asLong();
        assertThat(conversationRepository.existsById(targetConvId)).isTrue();

        MvcResult pausedTurn = mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "message": "DELETE_CONV:%d"
                                }
                                """.formatted(targetConvId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskStatus").value("AWAITING_APPROVAL"))
                .andExpect(jsonPath("$.pendingApproval.status").value("PENDING"))
                .andExpect(jsonPath("$.pendingApproval.toolName").value("delete_conversation"))
                .andReturn();

        long approvalId = objectMapper.readTree(pausedTurn.getResponse().getContentAsString())
                .get("pendingApproval").get("id").asLong();

        // Conversation must NOT be deleted before explicit approval
        assertThat(conversationRepository.existsById(targetConvId)).isTrue();

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"))
                .andExpect(jsonPath("$.executionOutcome").value(
                        "Conversation #%d was permanently deleted and verified removed.".formatted(targetConvId)
                ));

        assertThat(conversationRepository.existsById(targetConvId)).isFalse();

        // Second approval attempt must return 409 Conflict
        mockMvc.perform(post("/api/v1/approvals/{id}/approve", approvalId))
                .andExpect(status().isConflict());
    }

    @Test
    void cancelsActionSafelyWhenDenied() throws Exception {
        MvcResult createdConv = mockMvc.perform(post("/api/v1/conversations")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "title": "Protected Thread" }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        long targetConvId = objectMapper.readTree(createdConv.getResponse().getContentAsString()).get("id").asLong();

        MvcResult pausedTurn = mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "message": "DELETE_CONV:%d" }
                                """.formatted(targetConvId)))
                .andExpect(status().isOk())
                .andReturn();

        long approvalId = objectMapper.readTree(pausedTurn.getResponse().getContentAsString())
                .get("pendingApproval").get("id").asLong();

        mockMvc.perform(post("/api/v1/approvals/{id}/deny", approvalId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("DENIED"));

        assertThat(conversationRepository.existsById(targetConvId)).isTrue();
    }
}
