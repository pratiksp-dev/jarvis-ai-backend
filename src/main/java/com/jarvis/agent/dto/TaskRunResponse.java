package com.jarvis.agent.dto;

import com.jarvis.agent.model.TaskRun;
import com.jarvis.agent.model.TaskStatus;
import java.time.Instant;
import java.util.List;

/**
 * Full status view of an agent task run, its tool execution audit logs, and any approvals.
 */
public record TaskRunResponse(
        Long id,
        Long conversationId,
        String goalText,
        TaskStatus status,
        String resultSummary,
        String errorMessage,
        Instant createdAt,
        Instant updatedAt,
        List<ToolExecutionLogResponse> toolLogs,
        List<ApprovalRequestResponse> approvals
) {
    public static TaskRunResponse from(
            TaskRun run,
            List<ToolExecutionLogResponse> toolLogs,
            List<ApprovalRequestResponse> approvals
    ) {
        return new TaskRunResponse(
                run.getId(),
                run.getConversation().getId(),
                run.getGoalText(),
                run.getStatus(),
                run.getResultSummary(),
                run.getErrorMessage(),
                run.getCreatedAt(),
                run.getUpdatedAt(),
                toolLogs,
                approvals
        );
    }
}
