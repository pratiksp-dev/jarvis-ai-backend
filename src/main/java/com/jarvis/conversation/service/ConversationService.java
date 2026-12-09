package com.jarvis.conversation.service;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.conversation.dto.ConversationSummaryResponse;
import com.jarvis.conversation.dto.CreateConversationRequest;
import com.jarvis.conversation.dto.MessageResponse;
import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.conversation.repository.MessageRepository;
import com.jarvis.device.model.Device;
import com.jarvis.device.repository.DeviceRepository;
import java.util.List;
import java.util.Locale;
import org.springframework.data.domain.Page;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages synchronized conversation threads and message history across devices.
 */
@Service
public class ConversationService {

    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final DeviceRepository deviceRepository;

    public ConversationService(
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            DeviceRepository deviceRepository
    ) {
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.deviceRepository = deviceRepository;
    }

    @Transactional(readOnly = true)
    public Page<ConversationSummaryResponse> listConversations(int page, int size) {
        int safePage = Math.max(0, page);
        int safeSize = Math.min(50, Math.max(1, size));
        return conversationRepository.findAllByOrderByUpdatedAtDesc(PageRequest.of(safePage, safeSize))
                .map(conv -> ConversationSummaryResponse.from(
                        conv,
                        messageRepository.countByConversationId(conv.getId())
                ));
    }

    @Transactional
    public ConversationSummaryResponse createConversation(CreateConversationRequest request) {
        String title = (request != null && request.title() != null && !request.title().isBlank())
                ? request.title().trim()
                : "New Session";
        Device device = resolveDevice(request != null ? request.deviceUid() : null);
        Conversation saved = conversationRepository.save(new Conversation(title, device));
        return ConversationSummaryResponse.from(saved, 0L);
    }

    @Transactional(readOnly = true)
    public List<MessageResponse> getMessages(Long conversationId) {
        if (!conversationRepository.existsById(conversationId)) {
            throw new ResourceNotFoundException("Conversation not found: " + conversationId);
        }
        return messageRepository.findByConversationIdOrderByCreatedAtAsc(conversationId).stream()
                .map(MessageResponse::from)
                .toList();
    }

    @Transactional
    public void deleteConversation(Long conversationId) {
        if (!conversationRepository.existsById(conversationId)) {
            throw new ResourceNotFoundException("Conversation not found: " + conversationId);
        }
        messageRepository.deleteByConversationId(conversationId);
        conversationRepository.deleteById(conversationId);
    }

    private Device resolveDevice(String deviceUid) {
        if (deviceUid == null || deviceUid.isBlank()) {
            return null;
        }
        return deviceRepository.findByDeviceUid(deviceUid.trim().toLowerCase(Locale.ROOT)).orElse(null);
    }
}
