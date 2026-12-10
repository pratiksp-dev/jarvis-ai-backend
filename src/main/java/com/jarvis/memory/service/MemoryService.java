package com.jarvis.memory.service;

import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.device.model.Device;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.memory.dto.CreateMemoryRequest;
import com.jarvis.memory.dto.MemoryResponse;
import com.jarvis.memory.dto.UpdateMemoryRequest;
import com.jarvis.memory.model.Memory;
import com.jarvis.memory.model.MemoryCategory;
import com.jarvis.memory.model.MemorySourceType;
import com.jarvis.memory.repository.MemoryRepository;
import java.util.Arrays;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import java.util.stream.Collectors;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Manages owner-isolated persistent memories with secret filtering and relevance ranking.
 */
@Service
public class MemoryService {

    private final MemoryRepository memoryRepository;
    private final ConversationRepository conversationRepository;
    private final DeviceRepository deviceRepository;
    private final SecretRedactionGuard secretGuard;

    public MemoryService(
            MemoryRepository memoryRepository,
            ConversationRepository conversationRepository,
            DeviceRepository deviceRepository,
            SecretRedactionGuard secretGuard
    ) {
        this.memoryRepository = memoryRepository;
        this.conversationRepository = conversationRepository;
        this.deviceRepository = deviceRepository;
        this.secretGuard = secretGuard;
    }

    @Transactional
    public MemoryResponse createMemory(CreateMemoryRequest request) {
        String trimmed = request.content().trim();
        secretGuard.assertNoSecrets(trimmed);

        String owner = normalizeOwner(request.ownerKey());
        MemoryCategory category = request.category() != null ? request.category() : MemoryCategory.GENERAL;
        MemorySourceType source = request.sourceType() != null ? request.sourceType() : MemorySourceType.EXPLICIT_USER;
        Conversation conv = request.conversationId() != null
                ? conversationRepository.findById(request.conversationId()).orElse(null)
                : null;
        Device device = resolveDevice(request.deviceUid());

        Memory saved = memoryRepository.save(new Memory(owner, category, trimmed, source, conv, device));
        return MemoryResponse.from(saved);
    }

    @Transactional(readOnly = true)
    public List<MemoryResponse> listMemories(String ownerKey, MemoryCategory category, String query) {
        String owner = normalizeOwner(ownerKey);
        List<Memory> base = category != null
                ? memoryRepository.findByOwnerKeyAndCategoryOrderByUpdatedAtDesc(owner, category)
                : memoryRepository.findByOwnerKeyOrderByUpdatedAtDesc(owner);

        if (query == null || query.isBlank()) {
            return base.stream().map(MemoryResponse::from).toList();
        }
        String needle = query.trim().toLowerCase(Locale.ROOT);
        Set<String> tokens = tokenize(needle);
        return base.stream()
                .filter(m -> {
                    String lower = m.getContent().toLowerCase(Locale.ROOT);
                    if (lower.contains(needle)) return true;
                    return tokens.stream().anyMatch(lower::contains);
                })
                .map(MemoryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public List<MemoryResponse> findRelevantForPrompt(String ownerKey, String userQuery, int limit) {
        String owner = normalizeOwner(ownerKey);
        List<Memory> all = memoryRepository.findByOwnerKeyOrderByUpdatedAtDesc(owner);
        if (all.isEmpty()) {
            return List.of();
        }
        Set<String> queryTokens = tokenize(userQuery);
        int safeLimit = Math.max(1, Math.min(limit, 10));

        return all.stream()
                .sorted(Comparator.comparingInt((Memory m) -> scoreMemory(m, queryTokens)).reversed()
                        .thenComparing(Memory::getUpdatedAt, Comparator.nullsLast(Comparator.reverseOrder())))
                .limit(safeLimit)
                .map(MemoryResponse::from)
                .toList();
    }

    @Transactional(readOnly = true)
    public MemoryResponse getMemory(Long id, String ownerKey) {
        String owner = normalizeOwner(ownerKey);
        Memory memory = memoryRepository.findByIdAndOwnerKey(id, owner)
                .orElseThrow(() -> new ResourceNotFoundException("Memory not found: " + id));
        return MemoryResponse.from(memory);
    }

    @Transactional
    public MemoryResponse updateMemory(Long id, UpdateMemoryRequest request) {
        String owner = normalizeOwner(request.ownerKey());
        String trimmed = request.content().trim();
        secretGuard.assertNoSecrets(trimmed);

        Memory memory = memoryRepository.findByIdAndOwnerKey(id, owner)
                .orElseThrow(() -> new ResourceNotFoundException("Memory not found: " + id));
        memory.updateDetails(request.category(), trimmed);
        return MemoryResponse.from(memoryRepository.save(memory));
    }

    @Transactional
    public void deleteMemory(Long id, String ownerKey) {
        String owner = normalizeOwner(ownerKey);
        Memory memory = memoryRepository.findByIdAndOwnerKey(id, owner)
                .orElseThrow(() -> new ResourceNotFoundException("Memory not found: " + id));
        memoryRepository.delete(memory);
    }

    private int scoreMemory(Memory memory, Set<String> queryTokens) {
        int score = (memory.getCategory() == MemoryCategory.PROFILE || memory.getCategory() == MemoryCategory.PREFERENCE) ? 2 : 0;
        if (!queryTokens.isEmpty()) {
            String lower = memory.getContent().toLowerCase(Locale.ROOT);
            for (String token : queryTokens) {
                if (lower.contains(token)) {
                    score += 5;
                }
            }
        }
        return score;
    }

    private Set<String> tokenize(String text) {
        if (text == null || text.isBlank()) {
            return Set.of();
        }
        return Arrays.stream(text.toLowerCase(Locale.ROOT).split("[^\\p{L}\\p{N}]+"))
                .filter(tok -> tok.length() >= 3)
                .collect(Collectors.toSet());
    }

    private String normalizeOwner(String ownerKey) {
        return (ownerKey == null || ownerKey.isBlank()) ? Memory.DEFAULT_OWNER_KEY : ownerKey.trim();
    }

    private Device resolveDevice(String deviceUid) {
        if (deviceUid == null || deviceUid.isBlank()) {
            return null;
        }
        return deviceRepository.findByDeviceUid(deviceUid.trim().toLowerCase(Locale.ROOT)).orElse(null);
    }
}
