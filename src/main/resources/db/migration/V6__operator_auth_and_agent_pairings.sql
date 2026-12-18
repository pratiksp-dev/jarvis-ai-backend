-- TEJAS Relay M1: Operator passcode lockout/sessions and authenticated Windows agent pairings.

ALTER TABLE device_sessions
    ADD COLUMN session_secret_hash VARCHAR(128) NULL;

ALTER TABLE device_sessions
    ADD COLUMN csrf_token VARCHAR(64) NULL;

ALTER TABLE device_sessions
    ADD COLUMN last_used_at TIMESTAMP(6) NULL;

ALTER TABLE assistant_settings
    ADD COLUMN failed_passcode_attempts INT NOT NULL DEFAULT 0;

ALTER TABLE assistant_settings
    ADD COLUMN passcode_locked_until TIMESTAMP(6) NULL;

CREATE TABLE agent_pairings (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    pairing_id VARCHAR(64) NOT NULL,
    device_id BIGINT NOT NULL,
    device_label VARCHAR(100) NOT NULL,
    secret_hash VARCHAR(128) NOT NULL,
    capabilities_json TEXT NULL,
    status VARCHAR(24) NOT NULL DEFAULT 'PAIRED',
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    revoked_at TIMESTAMP(6) NULL,
    last_connected_at TIMESTAMP(6) NULL,
    last_heartbeat_at TIMESTAMP(6) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_agent_pairings_pairing_id UNIQUE (pairing_id),
    CONSTRAINT fk_agent_pairings_device FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE CASCADE
);

CREATE INDEX idx_agent_pairings_device_revoked ON agent_pairings (device_id, revoked);
CREATE INDEX idx_agent_pairings_status_hb ON agent_pairings (status, last_heartbeat_at);
