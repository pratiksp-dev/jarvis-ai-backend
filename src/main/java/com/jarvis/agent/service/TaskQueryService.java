package com.jarvis.agent.service;

import com.jarvis.agent.dto.ApprovalRequestResponse;
import com.jarvis.agent.dto.TaskRunResponse;
import com.jarvis.agent.dto.ToolExecutionLogResponse;
import com.jarvis.agent.model.TaskRun;
import com.jarvis.agent.repository.ApprovalRequestRepository;
import com.jarvis.agent.repository.TaskRunRepository;
import com.jarvis.agent.repository.ToolExecutionLogRepository;
import com.jarvis.common.exception.ResourceNotFoundException;
import java.util.List;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

/**
 * Read-only query service inspecting task runs, tool execution logs, and approval histories.
 */
@Service
public class TaskQueryService {

    private final TaskRunRepository taskRunRepository;
    private final ToolExecutionLogRepository toolLogRepository;
    private final ApprovalRequestRepository approvalRepository;

    public TaskQueryService(
            TaskRunRepository taskRunRepository,
            ToolExecutionLogRepository toolLogRepository,
            ApprovalRequestRepository approvalRepository
    ) {
        this.taskRunRepository = taskRunRepository;
        this.toolLogRepository = toolLogRepository;
        this.approvalRepository = approvalRepository;
    }

    @Transactional(readOnly = true)
    public TaskRunResponse getTask(Long taskId) {
        TaskRun run = taskRunRepository.findById(taskId)
                .orElseThrow(() -> new ResourceNotFoundException("Task run not found: " + taskId));
        return toResponse(run);
    }

    @Transactional(readOnly = true)
    public List<TaskRunResponse> listForConversation(Long conversationId) {
        return taskRunRepository.findTop20ByConversationIdOrderByCreatedAtDesc(conversationId).stream()
                .map(this::toResponse)
                .toList();
    }

    private TaskRunResponse toResponse(TaskRun run) {
        List<ToolExecutionLogResponse> logs = toolLogRepository.findByTaskRunIdOrderByCreatedAtAsc(run.getId()).stream()
                .map(ToolExecutionLogResponse::from)
                .toList();
        List<ApprovalRequestResponse> approvals = approvalRepository.findByTaskRunIdOrderByCreatedAtDesc(run.getId()).stream()
                .map(a -> ApprovalRequestResponse.from(a, null))
                .toList();
        return TaskRunResponse.from(run, logs, approvals);
    }
}
