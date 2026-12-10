package com.jarvis.memory;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.hasItem;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.delete;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.put;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.model.ToolCall;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.memory.repository.MemoryRepository;
import java.util.ArrayList;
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

@SpringBootTest(properties = "app.ai.primary-provider=memory-test-stub")
@AutoConfigureMockMvc
@ActiveProfiles("test")
class MemoryAndAgentFlowIntegrationTest {

    @TestConfiguration
    static class StubMemoryAIConfig {
        @Bean
        RecordingMemoryStubAIProvider memoryTestStubProvider() {
            return new RecordingMemoryStubAIProvider();
        }
    }

    static class RecordingMemoryStubAIProvider implements AIProvider {
        private final List<AIRequest> recorded = new ArrayList<>();

        @Override
        public String providerId() {
            return "memory-test-stub";
        }

        @Override
        public boolean isConfigured() {
            return true;
        }

        @Override
        public AIResponse generateReply(AIRequest request) {
            recorded.add(request);
            String prompt = request.userMessage() != null ? request.userMessage() : "";
            if (prompt.startsWith("Remember that ")) {
                String fact = prompt.substring("Remember that ".length()).trim();
                return new AIResponse(
                        "",
                        providerId(),
                        12,
                        20,
                        List.of(new ToolCall("c-save", "save_memory", Map.of("category", "PREFERENCE", "content", fact)))
                );
            }
            if (prompt.startsWith("SUGGEST_MEM:")) {
                String fact = prompt.substring("SUGGEST_MEM:".length()).trim();
                return new AIResponse(
                        "",
                        providerId(),
                        12,
                        20,
                        List.of(new ToolCall("c-sug", "suggest_memory", Map.of("category", "PREFERENCE", "content", fact)))
                );
            }
            if (prompt.startsWith("DEL_MEM:")) {
                long id = Long.parseLong(prompt.substring("DEL_MEM:".length()).trim());
                return new AIResponse(
                        "",
                        providerId(),
                        10,
                        15,
                        List.of(new ToolCall("c-del", "delete_memory", Map.of("memoryId", id)))
                );
            }
            if (prompt.isEmpty() && !request.history().isEmpty()) {
                return new AIResponse("Memory saved and verified.", providerId(), 15, 20);
            }
            return new AIResponse("Checked context.", providerId(), 10, 15);
        }

        List<AIRequest> getRecorded() {
            return recorded;
        }
    }

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private ObjectMapper objectMapper;

    @Autowired
    private MemoryRepository memoryRepository;

    @Autowired
    private RecordingMemoryStubAIProvider stubProvider;

    @Test
    void registersAllFm2ToolsIncludingWebNewsCurrencyAndMemories() throws Exception {
        mockMvc.perform(get("/api/v1/tools"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$[*].name", hasItem("web_search")))
                .andExpect(jsonPath("$[*].name", hasItem("read_webpage")))
                .andExpect(jsonPath("$[*].name", hasItem("get_news")))
                .andExpect(jsonPath("$[*].name", hasItem("convert_currency")))
                .andExpect(jsonPath("$[*].name", hasItem("save_memory")))
                .andExpect(jsonPath("$[*].name", hasItem("suggest_memory")))
                .andExpect(jsonPath("$[*].name", hasItem("recall_memories")))
                .andExpect(jsonPath("$[*].name", hasItem("update_memory")))
                .andExpect(jsonPath("$[*].name", hasItem("delete_memory")));
    }

    @Test
    void savesExplicitMemoryRecallsAcrossNewConversationAndRequiresApprovalForSuggestionsAndDeletion() throws Exception {
        stubProvider.getRecorded().clear();

        // 1. Explicitly save memory in Conversation 1
        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "message": "Remember that my preferred coffee is black filter coffee" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.reply").value("Memory saved and verified."));

        // 2. Start brand new Conversation 2 and verify saved memory is injected into prompt context
        mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "message": "What coffee do I like?" }
                                """))
                .andExpect(status().isOk());

        AIRequest newConvRequest = stubProvider.getRecorded().get(stubProvider.getRecorded().size() - 1);
        assertThat(newConvRequest.systemPrompt()).contains("black filter coffee");

        // 3. Suggest memory requires explicit user approval before saving
        MvcResult suggestion = mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "message": "SUGGEST_MEM:User prefers morning briefings at 8 AM" }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskStatus").value("AWAITING_APPROVAL"))
                .andExpect(jsonPath("$.pendingApproval.toolName").value("suggest_memory"))
                .andReturn();

        long suggestionApprovalId = objectMapper.readTree(suggestion.getResponse().getContentAsString())
                .get("pendingApproval").get("id").asLong();

        assertThat(memoryRepository.findByOwnerKeyOrderByUpdatedAtDesc("local-owner"))
                .noneMatch(m -> m.getContent().contains("8 AM"));

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", suggestionApprovalId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        assertThat(memoryRepository.findByOwnerKeyOrderByUpdatedAtDesc("local-owner"))
                .anyMatch(m -> m.getContent().contains("8 AM"));

        // 4. Deleting a memory via tool requires approval too
        Long targetMemoryId = memoryRepository.findByOwnerKeyOrderByUpdatedAtDesc("local-owner").get(0).getId();
        MvcResult delPaused = mockMvc.perform(post("/api/v1/chat")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                { "message": "DEL_MEM:%d" }
                                """.formatted(targetMemoryId)))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.taskStatus").value("AWAITING_APPROVAL"))
                .andReturn();

        long delApprovalId = objectMapper.readTree(delPaused.getResponse().getContentAsString())
                .get("pendingApproval").get("id").asLong();

        assertThat(memoryRepository.existsById(targetMemoryId)).isTrue();

        mockMvc.perform(post("/api/v1/approvals/{id}/approve", delApprovalId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.status").value("APPROVED"));

        assertThat(memoryRepository.existsById(targetMemoryId)).isFalse();
    }

    @Test
    void enforcesMemoryCrudOwnerIsolationAndRejectsSecrets() throws Exception {
        // Reject API keys or passwords
        mockMvc.perform(post("/api/v1/memories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "category": "GENERAL",
                                  "content": "My password=supersecret123"
                                }
                                """))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("Cannot store passwords, API keys, or authentication secrets in memory."));

        String syntheticApiKeyToken = "AQ." + "Ab" + "SyntheticTestToken00000000000000";
        mockMvc.perform(post("/api/v1/memories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"category\":\"GENERAL\",\"content\":\"" + syntheticApiKeyToken + "\"}"))
                .andExpect(status().isBadRequest());

        // Create, update, isolate by ownerKey, and delete
        MvcResult created = mockMvc.perform(post("/api/v1/memories")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerKey": "user-alpha",
                                  "category": "CONTACT",
                                  "content": "Joseph lives in Pune"
                                }
                                """))
                .andExpect(status().isCreated())
                .andReturn();

        long memId = objectMapper.readTree(created.getResponse().getContentAsString()).get("id").asLong();

        // Another owner cannot read or update user-alpha's memory
        mockMvc.perform(get("/api/v1/memories?ownerKey=user-beta"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.length()").value(0));

        mockMvc.perform(put("/api/v1/memories/{id}", memId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerKey": "user-beta",
                                  "category": "CONTACT",
                                  "content": "Tamper"
                                }
                                """))
                .andExpect(status().isNotFound());

        // Owner updates and deletes cleanly
        mockMvc.perform(put("/api/v1/memories/{id}", memId)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {
                                  "ownerKey": "user-alpha",
                                  "category": "CONTACT",
                                  "content": "Joseph lives in Baner, Pune"
                                }
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.content").value("Joseph lives in Baner, Pune"));

        mockMvc.perform(delete("/api/v1/memories/{id}?ownerKey=user-alpha", memId))
                .andExpect(status().isNoContent());
    }
}
