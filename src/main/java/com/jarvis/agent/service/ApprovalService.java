package com.jarvis.agent.service;

import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import com.jarvis.agent.dto.ApprovalRequestResponse;
import com.jarvis.agent.model.ApprovalRequest;
import com.jarvis.agent.model.ApprovalStatus;
import com.jarvis.agent.model.ExecutionStatus;
import com.jarvis.agent.model.TaskRun;
import com.jarvis.agent.model.TaskStatus;
import com.jarvis.agent.model.ToolExecutionLog;
import com.jarvis.agent.repository.ApprovalRequestRepository;
import com.jarvis.agent.repository.TaskRunRepository;
import com.jarvis.agent.repository.ToolExecutionLogRepository;
import com.jarvis.agent.tool.AgentTool;
import com.jarvis.agent.tool.ToolContext;
import com.jarvis.agent.tool.ToolExecutionResult;
import com.jarvis.agent.tool.ToolRegistry;
import com.jarvis.common.exception.ResourceNotFoundException;
import com.jarvis.conversation.model.Conversation;
import com.jarvis.conversation.model.InputMode;
import com.jarvis.conversation.model.Message;
import com.jarvis.conversation.model.MessageRole;
import com.jarvis.conversation.repository.ConversationRepository;
import com.jarvis.conversation.repository.MessageRepository;
import com.jarvis.device.model.Device;
import com.jarvis.device.repository.DeviceRepository;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Coordinates user approval decisions for sensitive tools, records execution audit logs,
 * and posts verified completion updates back into the originating conversation.
 */
@Service
public class ApprovalService {

    private static final TypeReference<Map<String, Object>> MAP_TYPE = new TypeReference<>() {};

    private final ApprovalRequestRepository approvalRepository;
    private final TaskRunRepository taskRunRepository;
    private final ToolExecutionLogRepository toolLogRepository;
    private final ToolRegistry toolRegistry;
    private final DeviceRepository deviceRepository;
    private final ConversationRepository conversationRepository;
    private final MessageRepository messageRepository;
    private final ObjectMapper objectMapper;

    public ApprovalService(
            ApprovalRequestRepository approvalRepository,
            TaskRunRepository taskRunRepository,
            ToolExecutionLogRepository toolLogRepository,
            ToolRegistry toolRegistry,
            DeviceRepository deviceRepository,
            ConversationRepository conversationRepository,
            MessageRepository messageRepository,
            ObjectMapper objectMapper
    ) {
        this.approvalRepository = approvalRepository;
        this.taskRunRepository = taskRunRepository;
        this.toolLogRepository = toolLogRepository;
        this.toolRegistry = toolRegistry;
        this.deviceRepository = deviceRepository;
        this.conversationRepository = conversationRepository;
        this.messageRepository = messageRepository;
        this.objectMapper = objectMapper;
    }

    @Transactional(readOnly = true)
    public List<ApprovalRequestResponse> listPending() {
        return approvalRepository.findByStatusOrderByCreatedAtDesc(ApprovalStatus.PENDING).stream()
                .map(req -> ApprovalRequestResponse.from(req, null))
                .toList();
    }

    @Transactional
    public ApprovalRequestResponse approve(Long approvalId, String deviceUid) {
        ApprovalRequest approval = loadPendingOrThrow(approvalId);
        Device decider = resolveDevice(deviceUid);
        TaskRun taskRun = approval.getTaskRun();

        AgentTool tool = toolRegistry.find(approval.getToolName())
                .orElseThrow(() -> new ResourceNotFoundException("Tool not registered: " + approval.getToolName()));

        approval.decide(ApprovalStatus.APPROVED, decider);
        approvalRepository.save(approval);

        taskRun.setStatus(TaskStatus.EXECUTING);
        taskRunRepository.save(taskRun);

        Map<String, Object> args = parseJsonMap(approval.getArgumentsJson());
        ToolContext context = new ToolContext(
                taskRun.getConversation().getId(),
                taskRun.getId(),
                deviceUid,
                null,
                null,
                null,
                null
        );

        long started = System.nanoTime();
        ToolExecutionResult result = tool.execute(context, args);
        long durationMs = (System.nanoTime() - started) / 1_000_000L;

        String resultJson = serializeSafe(result.data());
        toolLogRepository.save(new ToolExecutionLog(
                taskRun,
                tool.name(),
                tool.riskLevel(),
                approval.getArgumentsJson(),
                resultJson,
                result.success() ? ExecutionStatus.SUCCESS : ExecutionStatus.FAILED,
                result.verified(),
                durationMs
        ));

        if (result.success() && result.verified()) {
            taskRun.setStatus(TaskStatus.COMPLETED);
            taskRun.setResultSummary(result.summary());
        } else {
            taskRun.setStatus(TaskStatus.FAILED);
            taskRun.setErrorMessage(result.summary());
        }
        taskRunRepository.save(taskRun);

        Conversation conversation = taskRun.getConversation();
        messageRepository.save(new Message(
                conversation,
                decider,
                MessageRole.ASSISTANT,
                result.summary(),
                null,
                InputMode.TEXT,
                "agent-approval"
        ));
        conversation.touch();
        conversationRepository.save(conversation);

        return ApprovalRequestResponse.from(approval, result.summary());
    }

    @Transactional
    public ApprovalRequestResponse deny(Long approvalId, String deviceUid) {
        ApprovalRequest approval = loadPendingOrThrow(approvalId);
        Device decider = resolveDevice(deviceUid);
        TaskRun taskRun = approval.getTaskRun();

        approval.decide(ApprovalStatus.DENIED, decider);
        approvalRepository.save(approval);

        toolLogRepository.save(new ToolExecutionLog(
                taskRun,
                approval.getToolName(),
                approval.getRiskLevel(),
                approval.getArgumentsJson(),
                serializeSafe(Map.of("denied", true)),
                ExecutionStatus.DENIED,
                true,
                0L
        ));

        String outcome = "Action denied by user: " + approval.getActionSummary();
        taskRun.setStatus(TaskStatus.FAILED);
        taskRun.setErrorMessage(outcome);
        taskRunRepository.save(taskRun);

        Conversation conversation = taskRun.getConversation();
        messageRepository.save(new Message(
                conversation,
                decider,
                MessageRole.ASSISTANT,
                "Cancelled requested action as instructed.",
                null,
                InputMode.TEXT,
                "agent-approval"
        ));
        conversation.touch();
        conversationRepository.save(conversation);

        return ApprovalRequestResponse.from(approval, outcome);
    }

    private ApprovalRequest loadPendingOrThrow(Long approvalId) {
        ApprovalRequest approval = approvalRepository.findById(approvalId)
                .orElseThrow(() -> new ResourceNotFoundException("Approval request not found: " + approvalId));
        if (approval.getStatus() != ApprovalStatus.PENDING) {
            throw new IllegalStateException("Approval request #" + approvalId + " is already " + approval.getStatus());
        }
        return approval;
    }

    private Device resolveDevice(String deviceUid) {
        if (deviceUid == null || deviceUid.isBlank()) {
            return null;
        }
        return deviceRepository.findByDeviceUid(deviceUid.trim().toLowerCase(Locale.ROOT)).orElse(null);
    }

    private Map<String, Object> parseJsonMap(String json) {
        if (json == null || json.isBlank()) {
            return Map.of();
        }
        try {
            return objectMapper.readValue(json, MAP_TYPE);
        } catch (Exception ex) {
            return Map.of();
        }
    }

    private String serializeSafe(Object data) {
        try {
            return objectMapper.writeValueAsString(data);
        } catch (Exception ex) {
            return "{}";
        }
    }
}
