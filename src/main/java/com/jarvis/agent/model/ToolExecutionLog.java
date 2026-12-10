package com.jarvis.agent.model;

import jakarta.persistence.Column;
import jakarta.persistence.Entity;
import jakarta.persistence.EnumType;
import jakarta.persistence.Enumerated;
import jakarta.persistence.FetchType;
import jakarta.persistence.GeneratedValue;
import jakarta.persistence.GenerationType;
import jakarta.persistence.Id;
import jakarta.persistence.JoinColumn;
import jakarta.persistence.ManyToOne;
import jakarta.persistence.PrePersist;
import jakarta.persistence.Table;
import java.time.Instant;

/**
 * Audit record for each structured tool invocation and whether its outcome was verified.
 */
@Entity
@Table(name = "tool_execution_logs")
public class ToolExecutionLog {

    @Id
    @GeneratedValue(strategy = GenerationType.IDENTITY)
    private Long id;

    @ManyToOne(fetch = FetchType.LAZY, optional = false)
    @JoinColumn(name = "task_run_id", nullable = false)
    private TaskRun taskRun;

    @Column(name = "tool_name", nullable = false, length = 64)
    private String toolName;

    @Enumerated(EnumType.STRING)
    @Column(name = "risk_level", nullable = false, length = 32)
    private ToolRiskLevel riskLevel;

    @Column(name = "arguments_json", columnDefinition = "TEXT")
    private String argumentsJson;

    @Column(name = "result_json", columnDefinition = "TEXT")
    private String resultJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "execution_status", nullable = false, length = 24)
    private ExecutionStatus executionStatus;

    @Column(name = "verified", nullable = false)
    private boolean verified;

    @Column(name = "duration_ms", nullable = false)
    private long durationMs;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    protected ToolExecutionLog() {}

    public ToolExecutionLog(
            TaskRun taskRun,
            String toolName,
            ToolRiskLevel riskLevel,
            String argumentsJson,
            String resultJson,
            ExecutionStatus executionStatus,
            boolean verified,
            long durationMs
    ) {
        this.taskRun = taskRun;
        this.toolName = toolName;
        this.riskLevel = riskLevel;
        this.argumentsJson = argumentsJson;
        this.resultJson = resultJson;
        this.executionStatus = executionStatus;
        this.verified = verified;
        this.durationMs = durationMs;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public Long getId() {
        return id;
    }

    public TaskRun getTaskRun() {
        return taskRun;
    }

    public String getToolName() {
        return toolName;
    }

    public ToolRiskLevel getRiskLevel() {
        return riskLevel;
    }

    public String getArgumentsJson() {
        return argumentsJson;
    }

    public String getResultJson() {
        return resultJson;
    }

    public ExecutionStatus getExecutionStatus() {
        return executionStatus;
    }

    public boolean isVerified() {
        return verified;
    }

    public long getDurationMs() {
        return durationMs;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }
}
