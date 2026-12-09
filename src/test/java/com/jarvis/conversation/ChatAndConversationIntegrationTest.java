package com.jarvis.conversation;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.conversation.model.MessageRole;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;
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
import org.springframework.transaction.annotation.Transactional;

@SpringBootTest(properties = "app.ai.primary-provider=test-stub")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class ChatAndConversationIntegrationTest {

    @TestConfiguration
    static class StubProviderConfig {
        @Bean
        RecordingStubAIProvider testStubAIProvider() {
            return new RecordingStubAIProvider();
        }
    }

    static class RecordingStubAIProvider implements AIProvider {
        private final List<AIRequest> recordedRequests = new ArrayList<>();

        @Override
        public String providerId() {
            return "test-stub";
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AIResponse generateReply(AIRequest request) {
            recordedRequests.add(request);
            String reply = recordedRequests.size() == 1
                    ? "Namaste! Main Jarvis hoon."
                    : "Aapne abhi namaste kaha tha.";
            return new AIResponse(reply, providerId(), 24, 50);
        }

        List<AIRequest> getRecordedRequests() {
            return recordedRequests;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private RecordingStubAIProvider stubProvider;

    @Test
    void persistsMultiTurnConversationAndRetrievesHistory() throws Exception {
        stubProvider.getRecordedRequests().clear();

        String deviceUid = UUID.randomUUID().toString();
        mockMvc.perform(post("/api/v1/devices/register")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "deviceUid": "%s",
                                  "deviceName": "NODE-7X9A",
                                  "deviceType": "WINDOWS_PWA"
                                }
                                """.formatted(deviceUid)))
                .andExpect(status().isOk());

        MvcResult firstTurn = mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "deviceUid": "%s",
                                  "message": "Namaste Jarvis",
                                  "inputMode": "VOICE"
                                }
                                """.formatted(deviceUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Namaste! Main Jarvis hoon."))
                .andExpect(jsonPath("$.inputMode").value("VOICE"))
                .andReturn();

        JsonNode firstJson = objectMapper.readTree(firstTurn.getResponse().getContentAsString());
        long conversationId = firstJson.get("conversationId").asLong();

        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "conversationId": %d,
                                  "deviceUid": "%s",
                                  "message": "Maine kya kaha?",
                                  "inputMode": "VOICE"
                                }
                                """.formatted(conversationId, deviceUid)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.conversationId").value(conversationId))
                .andExpect(jsonPath("$.reply").value("Aapne abhi namaste kaha tha."));

        assertThat(stubProvider.getRecordedRequests()).hasSize(2);
        AIRequest secondAIRequest = stubProvider.getRecordedRequests().get(1);
        assertThat(secondAIRequest.history()).hasSize(2);
        assertThat(secondAIRequest.history().get(0).role()).isEqualTo(MessageRole.USER);
        assertThat(secondAIRequest.history().get(1).role()).isEqualTo(MessageRole.ASSISTANT);

        mockMvc.perform(get("/api/v1/conversations"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content[0].id").value(conversationId))
                .andExpect(jsonPath("$.content[0].messageCount").value(4));

        mockMvc.perform(get("/api/v1/conversations/{id}/messages", conversationId))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(4))
                .andExpect(jsonPath("$[0].content").value("Namaste Jarvis"))
                .andExpect(jsonPath("$[1].content").value("Namaste! Main Jarvis hoon."));

        mockMvc.perform(delete("/api/v1/conversations/{id}", conversationId))
                .andExpect(status().isNoContent());

        mockMvc.perform(get("/api/v1/conversations/{id}/messages", conversationId))
                .andExpect(status().isNotFound());
    }

    @Test
    void rejectsBlankChatMessageWith400ApiError() throws Exception {
        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "message": "   "
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Validation failed"))
                .andExpect(jsonPath("$.fieldErrors[0].field").value("message"));
    }
}
