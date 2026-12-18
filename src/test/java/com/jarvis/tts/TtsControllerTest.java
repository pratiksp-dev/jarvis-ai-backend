package com.jarvis.tts;

import static org.assertj.core.api.Assertions.assertThat;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.util.Map;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;

class TtsControllerTest {

    @Test
    void statusNeverExposesApiKeyAndReportsConfigurationState() {
        ElevenLabsTtsProperties props = new ElevenLabsTtsProperties();
        props.setApiKey("sk_test_secret_12345");
        props.setVoiceId("onwK4e9ZLuTAKqWW03F9");
        props.setModelId("eleven_multilingual_v2");

        ElevenLabsTtsService service = new ElevenLabsTtsService(props, new ObjectMapper());
        TtsController controller = new TtsController(service, props);

        Map<String, Object> status = controller.status();
        assertThat(status.get("provider")).isEqualTo("elevenlabs");
        assertThat(status.get("configured")).isEqualTo(true);
        assertThat(status.get("voiceId")).isEqualTo("onwK4e9ZLuTAKqWW03F9");
        assertThat(status.toString()).doesNotContain("sk_test_secret_12345");
    }

    @Test
    void speakValidatesInputAndRejectsUnconfiguredService() {
        ElevenLabsTtsProperties props = new ElevenLabsTtsProperties();
        ElevenLabsTtsService service = new ElevenLabsTtsService(props, new ObjectMapper());
        TtsController controller = new TtsController(service, props);

        ResponseEntity<?> unconfigured = controller.speak(Map.of("text", "Hello Jarvis"));
        assertThat(unconfigured.getStatusCode()).isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);

        props.setApiKey("sk_test_secret_12345");
        ResponseEntity<?> blankText = controller.speak(Map.of("text", "   "));
        assertThat(blankText.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);

        ResponseEntity<?> badVoice = controller.speak(Map.of("text", "Hello", "voiceId", "../bad/path"));
        assertThat(badVoice.getStatusCode()).isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void sanitizeForSpeechRemovesMarkdownAndUrls() {
        String cleaned = ElevenLabsTtsService.sanitizeForSpeech(
                "**Hello** from `Jarvis`! Visit https://example.com/test for details.");
        assertThat(cleaned).isEqualTo("Hello from Jarvis! Visit for details.");
    }
}
