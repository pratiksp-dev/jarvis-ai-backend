package com.jarvis.ai.provider;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.ai.exception.AIProviderUnavailableException;
import com.jarvis.ai.model.AIHistoryTurn;
import com.jarvis.ai.model.AIHistoryTurn.TurnKind;
import com.jarvis.ai.model.AIImageAttachment;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.model.ToolCall;
import com.jarvis.ai.model.ToolDefinition;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.config.AppProperties.AiProperties.GeminiProperties;
import com.jarvis.conversation.model.MessageRole;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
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
    private static final Logger log = LoggerFactory.getLogger(GeminiAIProvider.class);
    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final RestClient restClient;
    private final GeminiProperties config;
    private final ObjectMapper objectMapper = new ObjectMapper();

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
            log.warn("Gemini API error status {}: {}", ex.getStatusCode().value(), ex.getResponseBodyAsString());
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
                TurnKind kind = turn.kind() != null ? turn.kind() : TurnKind.TEXT;
                if (kind == TurnKind.TOOL_CALL && turn.toolCalls() != null && !turn.toolCalls().isEmpty()) {
                    List<Map<String, Object>> callParts = new ArrayList<>(turn.toolCalls().size());
                    for (ToolCall tc : turn.toolCalls()) {
                        Map<String, Object> fnCall = new LinkedHashMap<>();
                        fnCall.put("name", tc.name());
                        fnCall.put("args", tc.arguments() != null ? tc.arguments() : Map.of());
                        Map<String, Object> partMap = new LinkedHashMap<>();
                        partMap.put("functionCall", fnCall);
                        if (tc.signature() != null && !tc.signature().isBlank()) {
                            partMap.put("thoughtSignature", tc.signature());
                        }
                        callParts.add(partMap);
                    }
                    contents.add(Map.of("role", "model", "parts", callParts));
                    continue;
                }
                if (kind == TurnKind.TOOL_RESULT && turn.toolName() != null) {
                    Map<String, Object> fnResp = new LinkedHashMap<>();
                    fnResp.put("name", turn.toolName());
                    fnResp.put("response", turn.toolResponse() != null ? turn.toolResponse() : Map.of());
                    contents.add(Map.of(
                            "role", "user",
                            "parts", List.of(Map.of("functionResponse", fnResp))
                    ));
                    continue;
                }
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
        if ((request.userMessage() != null && !request.userMessage().isBlank())
                || (request.attachments() != null && !request.attachments().isEmpty())) {
            List<Map<String, Object>> userParts = new ArrayList<>();
            if (request.userMessage() != null && !request.userMessage().isBlank()) {
                userParts.add(Map.of("text", request.userMessage()));
            }
            if (request.attachments() != null) {
                for (AIImageAttachment att : request.attachments()) {
                    if (att != null && att.base64Data() != null && !att.base64Data().isBlank()) {
                        userParts.add(Map.of(
                                "inlineData",
                                Map.of("mimeType", att.mimeType(), "data", att.base64Data())
                        ));
                    }
                }
            }
            contents.add(Map.of("role", "user", "parts", userParts));
        }

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("systemInstruction", Map.of(
                "parts", List.of(Map.of("text", request.systemPrompt()))
        ));
        payload.put("contents", contents);
        if (request.tools() != null && !request.tools().isEmpty()) {
            List<Map<String, Object>> declarations = new ArrayList<>(request.tools().size());
            for (ToolDefinition tool : request.tools()) {
                Map<String, Object> decl = new LinkedHashMap<>();
                decl.put("name", tool.name());
                decl.put("description", tool.description());
                if (hasNonEmptyProperties(tool.parametersSchema())) {
                    decl.put("parameters", tool.parametersSchema());
                }
                declarations.add(decl);
            }
            payload.put("tools", List.of(Map.of("functionDeclarations", declarations)));
        }
        payload.put("generationConfig", Map.of(
                "temperature", 0.7,
                "maxOutputTokens", 1024
        ));
        return payload;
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
        List<ToolCall> toolCalls = new ArrayList<>();
        if (parts.isArray()) {
            int callIndex = 0;
            for (JsonNode part : parts) {
                boolean isThought = part.path("thought").asBoolean(false);
                String chunk = part.path("text").asText("");
                if (!isThought && !chunk.isEmpty()) {
                    if (!textBuilder.isEmpty()) {
                        textBuilder.append('\n');
                    }
                    textBuilder.append(chunk);
                }
                JsonNode fnCallNode = part.path("functionCall");
                if (fnCallNode.isObject() && !fnCallNode.path("name").asText("").isBlank()) {
                    String fnName = fnCallNode.path("name").asText().trim();
                    JsonNode argsNode = fnCallNode.path("args");
                    Map<String, Object> args = argsNode.isObject()
                            ? objectMapper.convertValue(argsNode, MAP_TYPE)
                            : Map.of();
                    String signature = part.path("thoughtSignature").asText("");
                    if (signature.isEmpty()) {
                        signature = part.path("thought_signature").asText("");
                    }
                    toolCalls.add(new ToolCall(
                            "call-" + (++callIndex),
                            fnName,
                            args,
                            signature.isEmpty() ? null : signature
                    ));
                }
            }
        }

        String replyText = textBuilder.toString().trim();
        if (replyText.isEmpty() && toolCalls.isEmpty()) {
            throw new AIProviderException("AI provider returned blank content");
        }

        JsonNode tokenNode = root.path("usageMetadata").path("totalTokenCount");
        Integer totalTokens = tokenNode.isInt() ? tokenNode.asInt() : null;

        return new AIResponse(replyText, PROVIDER_ID, totalTokens, latencyMs, List.copyOf(toolCalls));
    }

    private boolean hasNonEmptyProperties(Map<String, Object> schema) {
        if (schema == null || schema.isEmpty()) {
            return false;
        }
        Object props = schema.get("properties");
        return props instanceof Map<?, ?> map && !map.isEmpty();
    }
}
