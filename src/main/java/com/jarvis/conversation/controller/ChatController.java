package com.jarvis.conversation.controller;

import com.jarvis.auth.filter.OperatorAuthFilter;
import com.jarvis.conversation.dto.ChatRequest;
import com.jarvis.conversation.dto.ChatResponse;
import com.jarvis.conversation.service.ChatService;
import com.jarvis.device.model.DeviceSession;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.validation.Valid;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * REST endpoint for submitting text or voice utterances to Jarvis.
 */
@RestController
@RequestMapping("/api/v1/chat")
public class ChatController {

    private final ChatService chatService;

    public ChatController(ChatService chatService) {
        this.chatService = chatService;
    }

    @PostMapping
    public ResponseEntity<ChatResponse> chat(
            @Valid @RequestBody ChatRequest request,
            HttpServletRequest httpRequest
    ) {
        Object attr = httpRequest.getAttribute(OperatorAuthFilter.SESSION_ATTR);
        if (attr instanceof DeviceSession session && session.getDevice() != null) {
            ChatRequest boundRequest = new ChatRequest(
                    request.conversationId(),
                    session.getDevice().getDeviceUid(),
                    request.message(),
                    request.inputMode(),
                    request.languageTag(),
                    request.latitude(),
                    request.longitude(),
                    request.timeZone(),
                    request.localTime()
            );
            return ResponseEntity.ok(chatService.processTurn(boundRequest));
        }
        return ResponseEntity.ok(chatService.processTurn(request));
    }
}
