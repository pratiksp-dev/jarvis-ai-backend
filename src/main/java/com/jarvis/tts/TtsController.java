package com.jarvis.tts;

import java.util.Map;
import org.springframework.http.CacheControl;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

@RestController
@RequestMapping("/api/v1/tts")
public class TtsController {

    private final ElevenLabsTtsService ttsService;
    private final ElevenLabsTtsProperties properties;

    public TtsController(ElevenLabsTtsService ttsService, ElevenLabsTtsProperties properties) {
        this.ttsService = ttsService;
        this.properties = properties;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return Map.of(
                "provider", "elevenlabs",
                "configured", ttsService.isConfigured(),
                "voiceId", properties.getVoiceId() == null ? "" : properties.getVoiceId(),
                "modelId", properties.getModelId() == null ? "" : properties.getModelId()
        );
    }

    @PostMapping(value = "/speak", consumes = MediaType.APPLICATION_JSON_VALUE)
    public ResponseEntity<?> speak(@RequestBody(required = false) Map<String, Object> payload) {
        String text = payload != null && payload.get("text") != null ? String.valueOf(payload.get("text")) : "";
        String voiceId = payload != null && payload.get("voiceId") != null ? String.valueOf(payload.get("voiceId")) : null;

        try {
            byte[] audio = ttsService.synthesize(text, voiceId);
            return ResponseEntity.ok()
                    .contentType(MediaType.valueOf("audio/mpeg"))
                    .cacheControl(CacheControl.noStore())
                    .body(audio);
        } catch (IllegalArgumentException e) {
            return ResponseEntity.badRequest().body(Map.of("message", e.getMessage()));
        } catch (ElevenLabsTtsService.TtsUnavailableException e) {
            return ResponseEntity.status(HttpStatus.SERVICE_UNAVAILABLE).body(Map.of("message", e.getMessage()));
        } catch (ElevenLabsTtsService.TtsUpstreamException e) {
            return ResponseEntity.status(HttpStatus.BAD_GATEWAY).body(Map.of("message", e.getMessage()));
        }
    }
}
