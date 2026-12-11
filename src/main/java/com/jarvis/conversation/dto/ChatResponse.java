package com.jarvis.conversation.dto;

import com.jarvis.agent.dto.ApprovalRequestResponse;
import com.jarvis.agent.model.TaskStatus;
import com.jarvis.conversation.model.InputMode;
import java.time.Instant;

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
        ApprovalRequestResponse pendingApproval
) {
    public ChatResponse(
            Long conversationId,
            Long userMessageId,
            Long assistantMessageId,
            String reply,
            InputMode inputMode,
            Instant createdAt
    ) {
        this(conversationId, userMessageId, assistantMessageId, reply, inputMode, createdAt, null, TaskStatus.COMPLETED, null);
    }
}
