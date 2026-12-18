package com.jarvis.tts;

import com.fasterxml.jackson.databind.ObjectMapper;
import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.regex.Pattern;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.stereotype.Service;

/**
 * Server-side ElevenLabs Text-to-Speech client.
 * Keeps the ElevenLabs API key strictly on the backend and returns synthesized audio bytes.
 */
@Service
public class ElevenLabsTtsService {

    private static final Logger log = LoggerFactory.getLogger(ElevenLabsTtsService.class);
    private static final Pattern SAFE_VOICE_ID = Pattern.compile("^[A-Za-z0-9_-]{6,64}$");
    private static final int MAX_TEXT_LENGTH = 2500;

    private final ElevenLabsTtsProperties properties;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;

    public ElevenLabsTtsService(ElevenLabsTtsProperties properties, ObjectMapper objectMapper) {
        this.properties = properties;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofMillis(Math.max(2000, properties.getTimeoutMs())))
                .build();
    }

    public boolean isConfigured() {
        return properties.getApiKey() != null && !properties.getApiKey().isBlank()
                && properties.getVoiceId() != null && !properties.getVoiceId().isBlank();
    }

    public String getEffectiveVoiceId(String requestedVoiceId) {
        if (requestedVoiceId != null && !requestedVoiceId.isBlank()) {
            String trimmed = requestedVoiceId.trim();
            if (!SAFE_VOICE_ID.matcher(trimmed).matches()) {
                throw new IllegalArgumentException("Invalid ElevenLabs voiceId format.");
            }
            return trimmed;
        }
        return properties.getVoiceId() == null ? "" : properties.getVoiceId().trim();
    }

    public byte[] synthesize(String rawText, String requestedVoiceId) {
        if (!isConfigured()) {
            throw new TtsUnavailableException("ElevenLabs TTS is not configured on the server.");
        }
        if (rawText == null || rawText.isBlank()) {
            throw new IllegalArgumentException("Text is required for speech synthesis.");
        }

        String voiceId = getEffectiveVoiceId(requestedVoiceId);
        if (!SAFE_VOICE_ID.matcher(voiceId).matches()) {
            throw new IllegalArgumentException("Invalid ElevenLabs voiceId configured.");
        }

        String cleanText = sanitizeForSpeech(rawText);
        if (cleanText.isBlank()) {
            throw new IllegalArgumentException("Text contains no speakable content.");
        }

        String baseUrl = (properties.getBaseUrl() == null ? "https://api.elevenlabs.io" : properties.getBaseUrl())
                .replaceAll("/+$", "");
        URI endpoint = URI.create(baseUrl + "/v1/text-to-speech/" + voiceId);

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("text", cleanText);
        body.put("model_id", properties.getModelId() == null || properties.getModelId().isBlank()
                ? "eleven_multilingual_v2"
                : properties.getModelId().trim());
        body.put("voice_settings", Map.of(
                "stability", 0.5,
                "similarity_boost", 0.78,
                "style", 0.15,
                "use_speaker_boost", true
        ));

        try {
            String json = objectMapper.writeValueAsString(body);
            HttpRequest request = HttpRequest.newBuilder(endpoint)
                    .timeout(Duration.ofMillis(Math.max(3000, properties.getTimeoutMs())))
                    .header("xi-api-key", properties.getApiKey().trim())
                    .header("Accept", "audio/mpeg")
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(json))
                    .build();

            HttpResponse<byte[]> response = httpClient.send(request, HttpResponse.BodyHandlers.ofByteArray());
            if (response.statusCode() < 200 || response.statusCode() >= 300) {
                log.warn("ElevenLabs TTS returned HTTP {} for voiceId={}", response.statusCode(), voiceId);
                throw new TtsUpstreamException("ElevenLabs TTS failed with status " + response.statusCode());
            }
            byte[] audio = response.body();
            if (audio == null || audio.length == 0) {
                throw new TtsUpstreamException("ElevenLabs TTS returned an empty audio stream.");
            }
            return audio;
        } catch (InterruptedException e) {
            Thread.currentThread().interrupt();
            throw new TtsUpstreamException("ElevenLabs TTS request was interrupted.");
        } catch (IOException e) {
            log.warn("ElevenLabs TTS I/O failure: {}", e.getMessage());
            throw new TtsUpstreamException("Unable to reach ElevenLabs TTS service.");
        }
    }

    static String sanitizeForSpeech(String text) {
        String cleaned = text
                .replaceAll("```[\\s\\S]*?```", " ")
                .replaceAll("`([^`]*)`", "$1")
                .replaceAll("\\*\\*([^*]+)\\*\\*", "$1")
                .replaceAll("\\*([^*]+)\\*", "$1")
                .replaceAll("https?://\\S+", "")
                .replaceAll("\\s+", " ")
                .trim();
        if (cleaned.length() > MAX_TEXT_LENGTH) {
            cleaned = cleaned.substring(0, MAX_TEXT_LENGTH);
        }
        return cleaned;
    }

    public static class TtsUnavailableException extends RuntimeException {
        public TtsUnavailableException(String message) {
            super(message);
        }
    }

    public static class TtsUpstreamException extends RuntimeException {
        public TtsUpstreamException(String message) {
            super(message);
        }
    }
}
