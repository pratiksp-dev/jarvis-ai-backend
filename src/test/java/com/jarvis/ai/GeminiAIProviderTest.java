package com.jarvis.ai;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.header;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.jsonPath;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.method;
import static org.springframework.test.web.client.match.MockRestRequestMatchers.requestTo;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withServerError;
import static org.springframework.test.web.client.response.MockRestResponseCreators.withSuccess;

import com.jarvis.ai.exception.AIProviderException;
import com.jarvis.ai.exception.AIProviderUnavailableException;
import com.jarvis.ai.model.AIHistoryTurn;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.provider.GeminiAIProvider;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.config.AppProperties.AiProperties;
import com.jarvis.common.config.AppProperties.AiProperties.GeminiProperties;
import com.jarvis.common.config.AppProperties.CorsProperties;
import com.jarvis.common.config.AppProperties.SecurityProperties;
import com.jarvis.conversation.model.MessageRole;
import java.util.List;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.test.web.client.MockRestServiceServer;
import org.springframework.web.client.RestClient;

class GeminiAIProviderTest {

    @Test
    void sendsStructuredGeminiPayloadWithHeaderKeyAndParsesReply() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        AppProperties props = buildProps("secret-test-key");
        GeminiAIProvider provider = new GeminiAIProvider(builder, props);

        String responseJson = """
                {
                  "candidates": [
                    {
                      "content": {
                        "parts": [
                          { "text": "Namaste! How can I assist you today?" }
                        ]
                      }
                    }
                  ],
                  "usageMetadata": { "totalTokenCount": 42 }
                }
                """;

        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent"))
                .andExpect(method(HttpMethod.POST))
                .andExpect(header("x-goog-api-key", "secret-test-key"))
                .andExpect(jsonPath("$.systemInstruction.parts[0].text").value("You are Jarvis"))
                .andExpect(jsonPath("$.contents[0].role").value("user"))
                .andExpect(jsonPath("$.contents[1].role").value("model"))
                .andExpect(jsonPath("$.contents[2].parts[0].text").value("Mera din kaisa rahega?"))
                .andRespond(withSuccess(responseJson, MediaType.APPLICATION_JSON));

        AIResponse response = provider.generateReply(new AIRequest(
                "You are Jarvis",
                List.of(
                        new AIHistoryTurn(MessageRole.USER, "Hi"),
                        new AIHistoryTurn(MessageRole.ASSISTANT, "Hello!")
                ),
                "Mera din kaisa rahega?"
        ));

        assertThat(response.content()).isEqualTo("Namaste! How can I assist you today?");
        assertThat(response.providerId()).isEqualTo("gemini");
        assertThat(response.totalTokens()).isEqualTo(42);
        server.verify();
    }

    @Test
    void throwsUnavailableWhenApiKeyMissing() {
        GeminiAIProvider provider = new GeminiAIProvider(
                RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory()),
                buildProps("")
        );

        assertThat(provider.isConfigured()).isFalse();
        assertThatThrownBy(() -> provider.generateReply(new AIRequest("sys", List.of(), "hello")))
                .isInstanceOf(AIProviderUnavailableException.class);
    }

    @Test
    void throwsProviderExceptionOnUpstreamFailure() {
        RestClient.Builder builder = RestClient.builder().requestFactory(new SimpleClientHttpRequestFactory());
        MockRestServiceServer server = MockRestServiceServer.bindTo(builder).build();

        GeminiAIProvider provider = new GeminiAIProvider(builder, buildProps("secret-test-key"));
        server.expect(requestTo("https://generativelanguage.googleapis.com/v1beta/models/gemini-flash-lite-latest:generateContent"))
                .andRespond(withServerError());

        assertThatThrownBy(() -> provider.generateReply(new AIRequest("sys", List.of(), "hello")))
                .isInstanceOf(AIProviderException.class)
                .hasMessageContaining("500");
    }

    private AppProperties buildProps(String apiKey) {
        return new AppProperties(
                new AiProperties("gemini", 20, new GeminiProperties(
                        apiKey,
                        "https://generativelanguage.googleapis.com",
                        "gemini-flash-lite-latest",
                        5000
                )),
                new SecurityProperties(false),
                new CorsProperties(List.of("http://localhost:5173"))
        );
    }
}
