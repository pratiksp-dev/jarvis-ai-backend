package com.jarvis.conversation.dto;

import com.jarvis.agent.dto.ApprovalRequestResponse;
import com.jarvis.agent.model.TaskStatus;
import com.jarvis.conversation.model.InputMode;
import java.time.Instant;
import java.util.List;

/**
 * Response payload returned after Tejas processes a user turn, including task & approval state.
 */
public record ChatResponse(
        Long conversationId,
        Long userMessageId,
        Long assistantMessageId,
        String reply,
        InputMode inputMode,
        Instant createdAt,
        Long taskRunId,
        TaskStatus taskStatus,
        ApprovalRequestResponse pendingApproval,
        List<ClientActionResponse> clientActions
) {
    public ChatResponse(
            Long conversationId,
            Long userMessageId,
            Long assistantMessageId,
            String reply,
            InputMode inputMode,
            Instant createdAt
    ) {
        this(conversationId, userMessageId, assistantMessageId, reply, inputMode, createdAt, null, TaskStatus.COMPLETED, null, List.of());
    }

    public ChatResponse(
            Long conversationId,
            Long userMessageId,
            Long assistantMessageId,
            String reply,
            InputMode inputMode,
            Instant createdAt,
            Long taskRunId,
            TaskStatus taskStatus,
            ApprovalRequestResponse pendingApproval
    ) {
        this(conversationId, userMessageId, assistantMessageId, reply, inputMode, createdAt, taskRunId, taskStatus, pendingApproval, List.of());
    }
}
