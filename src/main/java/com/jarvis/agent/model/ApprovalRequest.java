package com.jarvis.agent.model;

import com.jarvis.device.model.Device;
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
 * Pending or decided user confirmation gate for sensitive or external tool executions.
 */
@Entity
@Table(name = "approval_requests")
public class ApprovalRequest {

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

    @Column(name = "action_summary", nullable = false, length = 500)
    private String actionSummary;

    @Column(name = "arguments_json", columnDefinition = "TEXT")
    private String argumentsJson;

    @Enumerated(EnumType.STRING)
    @Column(name = "status", nullable = false, length = 24)
    private ApprovalStatus status;

    @ManyToOne(fetch = FetchType.LAZY)
    @JoinColumn(name = "decided_by_device_id")
    private Device decidedByDevice;

    @Column(name = "created_at", nullable = false, updatable = false)
    private Instant createdAt;

    @Column(name = "decided_at")
    private Instant decidedAt;

    protected ApprovalRequest() {}

    public ApprovalRequest(
            TaskRun taskRun,
            String toolName,
            ToolRiskLevel riskLevel,
            String actionSummary,
            String argumentsJson
    ) {
        this.taskRun = taskRun;
        this.toolName = toolName;
        this.riskLevel = riskLevel;
        this.actionSummary = actionSummary;
        this.argumentsJson = argumentsJson;
        this.status = ApprovalStatus.PENDING;
    }

    @PrePersist
    void onCreate() {
        if (this.createdAt == null) {
            this.createdAt = Instant.now();
        }
    }

    public void decide(ApprovalStatus decision, Device device) {
        this.status = decision;
        this.decidedByDevice = device;
        this.decidedAt = Instant.now();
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

    public String getActionSummary() {
        return actionSummary;
    }

    public String getArgumentsJson() {
        return argumentsJson;
    }

    public ApprovalStatus getStatus() {
        return status;
    }

    public Device getDecidedByDevice() {
        return decidedByDevice;
    }

    public Instant getCreatedAt() {
        return createdAt;
    }

    public Instant getDecidedAt() {
        return decidedAt;
    }
}
