package com.jarvis.agent.dto;

import com.jarvis.agent.model.ApprovalRequest;
import com.jarvis.agent.model.ApprovalStatus;
import com.jarvis.agent.model.ToolRiskLevel;
import java.time.Instant;

/**
 * Summary of an approval gate awaiting or recording explicit user decision.
 */
public record ApprovalRequestResponse(
        Long id,
        Long taskRunId,
        Long conversationId,
        String toolName,
        ToolRiskLevel riskLevel,
        String actionSummary,
        ApprovalStatus status,
        Instant createdAt,
        Instant decidedAt,
        String executionOutcome
) {
    public static ApprovalRequestResponse from(ApprovalRequest req, String executionOutcome) {
        return new ApprovalRequestResponse(
                req.getId(),
                req.getTaskRun().getId(),
                req.getTaskRun().getConversation().getId(),
                req.getToolName(),
                req.getRiskLevel(),
                req.getActionSummary(),
                req.getStatus(),
                req.getCreatedAt(),
                req.getDecidedAt(),
                executionOutcome
        );
    }
}
