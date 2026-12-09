package com.jarvis.ai.provider;

import com.fasterxml.jackson.databind.JsonNode;
import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.ai.exception.AIProviderUnavailableException;
import com.jarvis.ai.model.AIHistoryTurn;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.config.AppProperties.AiProperties.GeminiProperties;
import com.jarvis.conversation.model.MessageRole;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

/**
 * Google Gemini REST implementation of {@link AIProvider}.
 */
@Component
public class GeminiAIProvider implements AIProvider {

    public static final String PROVIDER_ID = "gemini";

    private final RestClient restClient;
    private final GeminiProperties config;

    public GeminiAIProvider(RestClient.Builder restClientBuilder, AppProperties appProperties) {
        this.config = appProperties.ai() != null ? appProperties.ai().gemini() : null;
        String baseUrl = (this.config != null && this.config.baseUrl() != null && !this.config.baseUrl().isBlank())
                ? this.config.baseUrl()
                : "https://generativelanguage.googleapis.com";
        this.restClient = restClientBuilder.baseUrl(baseUrl).build();
    }

    @Override
    public String providerId() {
        return PROVIDER_ID;
    }

    @Override
    public boolean isConfigured() {
        return config != null && config.apiKey() != null && !config.apiKey().isBlank();
    }

    @Override
    public AIResponse generateReply(AIRequest request) {
        if (!isConfigured()) {
            throw new AIProviderUnavailableException(
                    "AI provider is not configured. Set GEMINI_API_KEY in backend environment."
            );
        }

        String model = (config.model() != null && !config.model().isBlank())
                ? config.model()
                : "gemini-flash-lite-latest";

        Map<String, Object> payload = buildPayload(request);
        long startNanos = System.nanoTime();

        try {
            JsonNode responseJson = restClient.post()
                    .uri("/v1beta/models/{model}:generateContent", model)
                    .contentType(MediaType.APPLICATION_JSON)
                    .header("x-goog-api-key", config.apiKey().trim())
                    .body(payload)
                    .retrieve()
                    .body(JsonNode.class);

            long latencyMs = (System.nanoTime() - startNanos) / 1_000_000L;
            return parseResponse(responseJson, latencyMs);
        } catch (RestClientResponseException ex) {
            throw new AIProviderException(
                    "Upstream AI service returned status " + ex.getStatusCode().value(),
                    ex
            );
        } catch (RestClientException ex) {
            throw new AIProviderException("Failed to communicate with AI provider", ex);
        }
    }

    private Map<String, Object> buildPayload(AIRequest request) {
        List<Map<String, Object>> contents = new ArrayList<>();
        if (request.history() != null) {
            for (AIHistoryTurn turn : request.history()) {
                if (turn.role() == MessageRole.SYSTEM || turn.content() == null || turn.content().isBlank()) {
                    continue;
                }
                String geminiRole = turn.role() == MessageRole.ASSISTANT ? "model" : "user";
                contents.add(Map.of(
                        "role", geminiRole,
                        "parts", List.of(Map.of("text", turn.content()))
                ));
            }
        }
        contents.add(Map.of(
                "role", "user",
                "parts", List.of(Map.of("text", request.userMessage()))
        ));

        return Map.of(
                "systemInstruction", Map.of(
                        "parts", List.of(Map.of("text", request.systemPrompt()))
                ),
                "contents", contents,
                "generationConfig", Map.of(
                        "temperature", 0.7,
                        "maxOutputTokens", 1024
                )
        );
    }

    private AIResponse parseResponse(JsonNode root, long latencyMs) {
        if (root == null) {
            throw new AIProviderException("Empty response received from AI provider");
        }

        JsonNode candidates = root.path("candidates");
        if (!candidates.isArray() || candidates.isEmpty()) {
            throw new AIProviderException("AI provider returned no candidates");
        }

        JsonNode parts = candidates.get(0).path("content").path("parts");
        StringBuilder textBuilder = new StringBuilder();
        if (parts.isArray()) {
            for (JsonNode part : parts) {
                String chunk = part.path("text").asText("");
                if (!chunk.isEmpty()) {
                    if (!textBuilder.isEmpty()) {
                        textBuilder.append('\n');
                    }
                    textBuilder.append(chunk);
                }
            }
        }

        String replyText = textBuilder.toString().trim();
        if (replyText.isEmpty()) {
            throw new AIProviderException("AI provider returned blank content");
        }

        JsonNode tokenNode = root.path("usageMetadata").path("totalTokenCount");
        Integer totalTokens = tokenNode.isInt() ? tokenNode.asInt() : null;

        return new AIResponse(replyText, PROVIDER_ID, totalTokens, latencyMs);
    }
}
