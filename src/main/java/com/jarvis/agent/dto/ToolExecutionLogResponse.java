package com.jarvis.agent.dto;

import com.jarvis.agent.model.ExecutionStatus;
import com.jarvis.agent.model.ToolExecutionLog;
import com.jarvis.agent.model.ToolRiskLevel;
import java.time.Instant;

/**
 * Audit view of an individual structured tool invocation within a task run.
 */
public record ToolExecutionLogResponse(
        Long id,
        String toolName,
        ToolRiskLevel riskLevel,
        ExecutionStatus executionStatus,
        boolean verified,
        long durationMs,
        String resultJson,
        Instant createdAt
) {
    public static ToolExecutionLogResponse from(ToolExecutionLog log) {
        return new ToolExecutionLogResponse(
                log.getId(),
                log.getToolName(),
                log.getRiskLevel(),
                log.getExecutionStatus(),
                log.isVerified(),
                log.getDurationMs(),
                log.getResultJson(),
                log.getCreatedAt()
        );
    }
}
