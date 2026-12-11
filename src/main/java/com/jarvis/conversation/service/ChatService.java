package com.jarvis.conversation.service;

import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.dto.ApprovalRequestResponse;
import com.jarvis.agent.model.ApprovalRequest;
import com.jarvis.agent.model.ExecutionStatus;
import com.jarvis.agent.model.TaskRun;
import com.jarvis.agent.model.TaskStatus;
import com.jarvis.agent.model.ToolExecutionLog;
import com.jarvis.agent.model.ToolRiskLevel;
import com.jarvis.agent.repository.ApprovalRequestRepository;
import com.jarvis.agent.repository.TaskRunRepository;
import com.jarvis.agent.repository.ToolExecutionLogRepository;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.agent.tool.ToolRegistry;
import com.jarvis.ai.model.AIHistoryTurn;
import com.jarvis.ai.model.AIRequest;
import com.jarvis.ai.model.AIResponse;
import com.jarvis.ai.model.ToolCall;
import com.jarvis.ai.model.ToolDefinition;
import com.jarvis.ai.provider.AIProvider;
import com.jarvis.ai.service.AIProviderRouter;
import com.jarvis.ai.service.JarvisPromptBuilder;
import com.jarvis.common.config.AppProperties;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.conversation.dto.ChatRequest;
import com.jarvis.conversation.dto.ChatResponse;
import com.jarvis.conversation.dto.ClientActionResponse;
import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.model.InputMode;
import com.jarvis.conversation.model.Message;
import com.jarvis.conversation.model.MessageRole;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.conversation.repository.MessageRepository;
import com.jarvis.device.model.Device;
import com.jarvis.device.repository.DeviceRepository;
import com.jarvis.integration.location.dto.ResolvedLocation;
import com.jarvis.integration.location.service.LocationService;
import com.jarvis.memory.dto.MemoryResponse;
import com.jarvis.memory.model.Memory;
import com.jarvis.memory.service.MemoryService;
import com.jarvis.settings.model.AssistantSettings;
import com.jarvis.settings.repository.AssistantSettingsRepository;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.data.domain.PageRequest;
import org.springframework.stereotype.Service;
import org.springframework.transaction.support.TransactionTemplate;

/**
 * Orchestrates conversational turns across the active {@link AIProvider}, structured {@link ToolRegistry},
 * human-in-the-loop approvals, execution audit logs, device telemetry, and MySQL persistence.
 */
@Service
public class ChatService {

    private static final int DEFAULT_CONTEXT_WINDOW = 20;
    private static final int MAX_TOOL_ROUNDS = 4;

    private final AIProviderRouter aiProviderRouter;
    private final JarvisPromptBuilder promptBuilder;
    private final ToolRegistry toolRegistry;
    private final LocationService locationService;
    private final MemoryService memoryService;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final DeviceRepository deviceRepository;
    private final AssistantSettingsRepository settingsRepository;
    private final TaskRunRepository taskRunRepository;
    private final ToolExecutionLogRepository toolLogRepository;
    private final ApprovalRequestRepository approvalRepository;
    private final AppProperties appProperties;
    private final TransactionTemplate transactionTemplate;
    private final ObjectMapper objectMapper;

    public ChatService(
            AIProviderRouter aiProviderRouter,
            JarvisPromptBuilder promptBuilder,
            ToolRegistry toolRegistry,
            LocationService locationService,
            MemoryService memoryService,
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            DeviceRepository deviceRepository,
            AssistantSettingsRepository settingsRepository,
            TaskRunRepository taskRunRepository,
            ToolExecutionLogRepository toolLogRepository,
            ApprovalRequestRepository approvalRepository,
            AppProperties appProperties,
            TransactionTemplate transactionTemplate,
            ObjectMapper objectMapper
    ) {
        this.aiProviderRouter = aiProviderRouter;
        this.promptBuilder = promptBuilder;
        this.toolRegistry = toolRegistry;
        this.locationService = locationService;
        this.memoryService = memoryService;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.deviceRepository = deviceRepository;
        this.settingsRepository = settingsRepository;
        this.taskRunRepository = taskRunRepository;
        this.toolLogRepository = toolLogRepository;
        this.approvalRepository = approvalRepository;
        this.appProperties = appProperties;
        this.transactionTemplate = transactionTemplate;
        this.objectMapper = objectMapper;
    }

    /**
     * Loads context, invokes the {@link AIProvider} outside DB write locks, executes structured tools
     * according to risk policy (or pauses for approval), and persists verified results atomically.
     */
    public ChatResponse processTurn(ChatRequest request) {
        String userText = request.message().trim();
        InputMode mode = request.inputMode() != null ? request.inputMode() : InputMode.TEXT;

        List<AIHistoryTurn> history = loadHistoryIfExisting(request.conversationId());
        AssistantSettings settings = settingsRepository.findById(AssistantSettings.DEFAULT_ROW_ID).orElse(null);
        String assistantName = settings != null ? settings.getAssistantName() : "Tejas";
        String deviceContext = buildDeviceContext(request);
        List<MemoryResponse> relevantMemories = memoryService.findRelevantForPrompt(
                Memory.DEFAULT_OWNER_KEY,
                userText,
                6
        );
        String systemPrompt = promptBuilder.buildSystemPrompt(assistantName, deviceContext, relevantMemories);

        TurnSession session = transactionTemplate.execute(status -> {
            Device device = resolveDevice(request.deviceUid());
            Conversation conversation = resolveOrCreateConversation(request.conversationId(), userText, device);
            Message userMessage = messageRepository.save(new Message(
                    conversation,
                    device,
                    MessageRole.USER,
                    userText,
                    request.languageTag(),
                    mode,
                    null
            ));
            TaskRun taskRun = taskRunRepository.save(new TaskRun(conversation, device, userText, TaskStatus.PLANNING));
            return new TurnSession(conversation, device, userMessage, taskRun);
        });

        AIProvider provider = aiProviderRouter.getPrimaryProvider();
        List<ToolDefinition> toolDefinitions = toolRegistry.getToolDefinitions();
        List<AIHistoryTurn> workingHistory = new ArrayList<>(history);
        ToolContext toolContext = new ToolContext(
                session.conversation().getId(),
                session.taskRun().getId(),
                request.deviceUid(),
                request.latitude(),
                request.longitude(),
                request.localTime(),
                request.timeZone()
        );

        try {
            AIResponse aiResponse = provider.generateReply(
                    new AIRequest(systemPrompt, List.copyOf(workingHistory), userText, toolDefinitions)
            );
            workingHistory.add(new AIHistoryTurn(MessageRole.USER, userText));

            int round = 0;
            boolean usedReadScreen = false;
            List<ClientActionResponse> clientActions = new ArrayList<>();
            while (aiResponse.hasToolCalls() && round < MAX_TOOL_ROUNDS) {
                round++;
                markTaskStatus(session.taskRun(), TaskStatus.EXECUTING);
                workingHistory.add(AIHistoryTurn.toolCallTurn(aiResponse.toolCalls()));

                for (ToolCall call : aiResponse.toolCalls()) {
                    AgentTool tool = toolRegistry.find(call.name()).orElse(null);
                    if (tool == null) {
                        Map<String, Object> errMap = Map.of("error", "Unknown tool: " + call.name());
                        recordToolLog(session.taskRun(), call.name(), ToolRiskLevel.LOW_REVERSIBLE,
                                call.arguments(), errMap, ExecutionStatus.FAILED, false, 0L);
                        workingHistory.add(AIHistoryTurn.toolResultTurn(call.name(), errMap));
                        continue;
                    }

                    if (tool.riskLevel().requiresApproval()) {
                        long prepStarted = System.nanoTime();
                        ToolExecutionResult prep = tool.prepareForApproval(toolContext, call.arguments());
                        if (prep == null) {
                            prep = ToolExecutionResult.verifiedSuccess("", Map.of());
                        }
                        long prepMs = (System.nanoTime() - prepStarted) / 1_000_000L;
                        if (!prep.success()) {
                            Map<String, Object> errPayload = new LinkedHashMap<>();
                            errPayload.put("success", false);
                            errPayload.put("verified", false);
                            errPayload.put("summary", prep.summary());
                            errPayload.put("data", prep.data());
                            recordToolLog(session.taskRun(), tool.name(), tool.riskLevel(),
                                    call.arguments(), errPayload, ExecutionStatus.FAILED, false, prepMs);
                            workingHistory.add(AIHistoryTurn.toolResultTurn(tool.name(), errPayload));
                            continue;
                        }
                        Map<String, Object> mergedArgs = new LinkedHashMap<>();
                        if (call.arguments() != null) {
                            mergedArgs.putAll(call.arguments());
                        }
                        if (prep.data() != null && !prep.data().isEmpty()) {
                            mergedArgs.putAll(prep.data());
                        }
                        ToolCall preparedCall = new ToolCall(call.callId(), call.name(), mergedArgs, call.signature());
                        return pauseForApproval(session, tool, preparedCall, mode, request.languageTag());
                    }

                    long started = System.nanoTime();
                    ToolExecutionResult result = tool.execute(toolContext, call.arguments());
                    long durationMs = (System.nanoTime() - started) / 1_000_000L;
                    if ("read_screen".equals(tool.name()) && result.success()) {
                        usedReadScreen = true;
                    }
                    collectClientAction(result, clientActions);

                    Map<String, Object> payload = new LinkedHashMap<>();
                    payload.put("success", result.success());
                    payload.put("verified", result.verified());
                    payload.put("summary", result.summary());
                    payload.put("data", result.data());

                    recordToolLog(
                            session.taskRun(),
                            tool.name(),
                            tool.riskLevel(),
                            call.arguments(),
                            payload,
                            result.success() ? ExecutionStatus.SUCCESS : ExecutionStatus.FAILED,
                            result.verified(),
                            durationMs
                    );
                    workingHistory.add(AIHistoryTurn.toolResultTurn(tool.name(), payload));
                }

                List<ToolDefinition> nextTools = (round < MAX_TOOL_ROUNDS) ? toolDefinitions : List.of();
                aiResponse = provider.generateReply(new AIRequest(systemPrompt, List.copyOf(workingHistory), "", nextTools));
            }

            if (aiResponse.hasToolCalls() && (aiResponse.content() == null || aiResponse.content().isBlank())) {
                aiResponse = new AIResponse(
                        "I gathered the requested tool data, please repeat your exact question to continue.",
                        aiResponse.providerId(),
                        aiResponse.totalTokens(),
                        aiResponse.latencyMs()
                );
            }

            if (usedReadScreen && aiResponse.content() != null
                    && !aiResponse.content().toLowerCase(java.util.Locale.ROOT).contains("gemini vision")) {
                aiResponse = new AIResponse(
                        aiResponse.content().trim()
                                + "\n\n(Inspected one ephemeral screen frame via Gemini Vision; the frame was discarded immediately and was not saved.)",
                        aiResponse.providerId(),
                        aiResponse.totalTokens(),
                        aiResponse.latencyMs()
                );
            }

            final List<ClientActionResponse> finalClientActions = List.copyOf(clientActions);
            final AIResponse finalResponse = aiResponse;
            return transactionTemplate.execute(status -> {
                Conversation conversation = session.conversation();
                TaskRun taskRun = session.taskRun();
                taskRun.setStatus(TaskStatus.COMPLETED);
                taskRun.setResultSummary(finalResponse.content());
                taskRunRepository.save(taskRun);

                Message assistantMessage = messageRepository.save(new Message(
                        conversation,
                        session.device(),
                        MessageRole.ASSISTANT,
                        finalResponse.content(),
                        request.languageTag(),
                        mode,
                        finalResponse.providerId()
                ));
                conversation.touch();
                conversationRepository.save(conversation);

                return new ChatResponse(
                        conversation.getId(),
                        session.userMessage().getId(),
                        assistantMessage.getId(),
                        assistantMessage.getContent(),
                        mode,
                        assistantMessage.getCreatedAt(),
                        taskRun.getId(),
                        TaskStatus.COMPLETED,
                        null,
                        finalClientActions
                );
            });
        } catch (RuntimeException ex) {
            transactionTemplate.executeWithoutResult(status -> {
                TaskRun taskRun = session.taskRun();
                taskRun.setStatus(TaskStatus.FAILED);
                taskRun.setErrorMessage(ex.getMessage());
                taskRunRepository.save(taskRun);
            });
            throw ex;
        }
    }

    private ChatResponse pauseForApproval(
            TurnSession session,
            AgentTool tool,
            ToolCall call,
            InputMode mode,
            String languageTag
    ) {
        String actionSummary = tool.summarizeForApproval(call.arguments());
        String argsJson = serializeSafe(call.arguments());

        return transactionTemplate.execute(status -> {
            TaskRun taskRun = session.taskRun();
            taskRun.setStatus(TaskStatus.AWAITING_APPROVAL);
            taskRunRepository.save(taskRun);

            ApprovalRequest savedApproval = approvalRepository.save(new ApprovalRequest(
                    taskRun,
                    tool.name(),
                    tool.riskLevel(),
                    actionSummary,
                    argsJson
            ));

            String promptText = actionSummary != null && actionSummary.trim().endsWith("?")
                    ? actionSummary.trim()
                    : "Are you sure you want to proceed: " + actionSummary;
            Conversation conversation = session.conversation();
            Message assistantMessage = messageRepository.save(new Message(
                    conversation,
                    session.device(),
                    MessageRole.ASSISTANT,
                    promptText,
                    languageTag,
                    mode,
                    "agent-policy"
            ));
            conversation.touch();
            conversationRepository.save(conversation);

            return new ChatResponse(
                    conversation.getId(),
                    session.userMessage().getId(),
                    assistantMessage.getId(),
                    assistantMessage.getContent(),
                    mode,
                    assistantMessage.getCreatedAt(),
                    taskRun.getId(),
                    TaskStatus.AWAITING_APPROVAL,
                    ApprovalRequestResponse.from(savedApproval, null)
            );
        });
    }

    private void markTaskStatus(TaskRun taskRun, TaskStatus nextStatus) {
        transactionTemplate.executeWithoutResult(status -> {
            taskRun.setStatus(nextStatus);
            taskRunRepository.save(taskRun);
        });
    }

    private void recordToolLog(
            TaskRun taskRun,
            String toolName,
            ToolRiskLevel riskLevel,
            Map<String, Object> arguments,
            Map<String, Object> result,
            ExecutionStatus execStatus,
            boolean verified,
            long durationMs
    ) {
        transactionTemplate.executeWithoutResult(status -> toolLogRepository.save(new ToolExecutionLog(
                taskRun,
                toolName,
                riskLevel,
                serializeSafe(arguments),
                serializeSafe(result),
                execStatus,
                verified,
                durationMs
        )));
    }

    private String buildDeviceContext(ChatRequest request) {
        String localTime = (request.localTime() != null && !request.localTime().isBlank())
                ? request.localTime().trim()
                : Instant.now().toString();
        String timeZone = (request.timeZone() != null && !request.timeZone().isBlank())
                ? request.timeZone().trim()
                : "UTC";

        String locationSegment;
        if (request.latitude() != null && request.longitude() != null) {
            String resolved = locationService.resolveCoordinates(request.latitude(), request.longitude())
                    .map(ResolvedLocation::formatted)
                    .filter(s -> !s.isBlank())
                    .orElse("GPS coordinates available (reverse lookup temporarily unavailable)");
            locationSegment = "Current Location: " + resolved;
        } else {
            locationSegment = "Location: unavailable (permission not granted or unsupported)";
        }

        return "Local Time: %s | TimeZone: %s | %s"
                .formatted(localTime, timeZone, locationSegment);
    }

    private List<AIHistoryTurn> loadHistoryIfExisting(Long conversationId) {
        if (conversationId == null) {
            return List.of();
        }
        if (!conversationRepository.existsById(conversationId)) {
            throw new ResourceNotFoundException("Conversation not found: " + conversationId);
        }
        int windowSize = appProperties.ai() != null && appProperties.ai().contextWindowMessages() > 0
                ? appProperties.ai().contextWindowMessages()
                : DEFAULT_CONTEXT_WINDOW;

        List<Message> recentDesc = messageRepository.findByConversationIdOrderByCreatedAtDesc(
                conversationId,
                PageRequest.of(0, windowSize)
        );
        if (recentDesc.isEmpty()) {
            return List.of();
        }
        List<AIHistoryTurn> chronological = new ArrayList<>(recentDesc.size());
        for (int i = recentDesc.size() - 1; i >= 0; i--) {
            Message msg = recentDesc.get(i);
            chronological.add(new AIHistoryTurn(msg.getRole(), msg.getContent()));
        }
        return Collections.unmodifiableList(chronological);
    }

    private Device resolveDevice(String deviceUid) {
        if (deviceUid == null || deviceUid.isBlank()) {
            return null;
        }
        return deviceRepository.findByDeviceUid(deviceUid.trim().toLowerCase(Locale.ROOT)).orElse(null);
    }

    private Conversation resolveOrCreateConversation(Long conversationId, String firstMessage, Device device) {
        if (conversationId != null) {
            return conversationRepository.findById(conversationId)
                    .orElseThrow(() -> new ResourceNotFoundException("Conversation not found: " + conversationId));
        }
        String title = firstMessage.length() <= 60 ? firstMessage : firstMessage.substring(0, 57) + "...";
        return conversationRepository.save(new Conversation(title, device));
    }

    private void collectClientAction(ToolExecutionResult result, List<ClientActionResponse> collector) {
        if (result == null || !result.success() || result.data() == null) {
            return;
        }
        Object rawAction = result.data().get("clientAction");
        if (!(rawAction instanceof Map<?, ?> actionMap)) {
            return;
        }
        String type = actionMap.get("type") != null ? String.valueOf(actionMap.get("type")).trim() : "";
        String url = actionMap.get("url") != null ? String.valueOf(actionMap.get("url")).trim() : "";
        String label = actionMap.get("label") != null ? String.valueOf(actionMap.get("label")).trim() : "Open Link";
        if ("OPEN_URL".equalsIgnoreCase(type) && url.matches("(?i)^https?://.+")) {
            collector.add(new ClientActionResponse("OPEN_URL", url, label.isBlank() ? "Open Link" : label));
        }
    }

    private String serializeSafe(Object value) {
        try {
            return objectMapper.writeValueAsString(value != null ? value : Map.of());
        } catch (Exception ex) {
            return "{}";
        }
    }

    private record TurnSession(
            Conversation conversation,
            Device device,
            Message userMessage,
            TaskRun taskRun
    ) {}
}
