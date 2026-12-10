-- TEJAS FM1: Task runs, tool execution audit logs, approval workflow, and default assistant name update.

CREATE TABLE task_runs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    device_id BIGINT NULL,
    goal_text TEXT NOT NULL,
    status VARCHAR(24) NOT NULL,
    result_summary TEXT NULL,
    error_message TEXT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_task_runs_conversation FOREIGN KEY (conversation_id) REFERENCES conversations (id) ON DELETE CASCADE,
    CONSTRAINT fk_task_runs_device FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE SET NULL
);

CREATE INDEX idx_task_runs_conv_created ON task_runs (conversation_id, created_at DESC);
CREATE INDEX idx_task_runs_status ON task_runs (status);

CREATE TABLE tool_execution_logs (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    task_run_id BIGINT NOT NULL,
    tool_name VARCHAR(64) NOT NULL,
    risk_level VARCHAR(32) NOT NULL,
    arguments_json TEXT NULL,
    result_json TEXT NULL,
    execution_status VARCHAR(24) NOT NULL,
    verified BOOLEAN NOT NULL DEFAULT FALSE,
    duration_ms BIGINT NOT NULL DEFAULT 0,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_tool_logs_task_run FOREIGN KEY (task_run_id) REFERENCES task_runs (id) ON DELETE CASCADE
);

CREATE INDEX idx_tool_logs_task_created ON tool_execution_logs (task_run_id, created_at ASC);

CREATE TABLE approval_requests (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    task_run_id BIGINT NOT NULL,
    tool_name VARCHAR(64) NOT NULL,
    risk_level VARCHAR(32) NOT NULL,
    action_summary VARCHAR(500) NOT NULL,
    arguments_json TEXT NULL,
    status VARCHAR(24) NOT NULL,
    decided_by_device_id BIGINT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    decided_at TIMESTAMP(6) NULL,
    CONSTRAINT fk_approvals_task_run FOREIGN KEY (task_run_id) REFERENCES task_runs (id) ON DELETE CASCADE,
    CONSTRAINT fk_approvals_device FOREIGN KEY (decided_by_device_id) REFERENCES devices (id) ON DELETE SET NULL
);

CREATE INDEX idx_approvals_status_created ON approval_requests (status, created_at DESC);
CREATE INDEX idx_approvals_task_run ON approval_requests (task_run_id);

UPDATE assistant_settings
SET assistant_name = 'Tejas'
WHERE id = 1 AND assistant_name = 'Jarvis';
