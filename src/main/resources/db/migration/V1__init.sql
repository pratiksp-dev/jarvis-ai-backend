-- Jarvis V1 Initial Schema
-- Managed by Flyway; Hibernate runs with ddl-auto=validate.

CREATE TABLE devices (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    device_uid VARCHAR(36) NOT NULL,
    device_name VARCHAR(100) NOT NULL,
    device_type VARCHAR(32) NOT NULL,
    last_seen_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_devices_uid UNIQUE (device_uid)
);

CREATE TABLE device_sessions (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    device_id BIGINT NOT NULL,
    token_id VARCHAR(36) NOT NULL,
    revoked BOOLEAN NOT NULL DEFAULT FALSE,
    revoked_at TIMESTAMP(6) NULL,
    expires_at TIMESTAMP(6) NOT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT uk_device_sessions_token_id UNIQUE (token_id),
    CONSTRAINT fk_device_sessions_device FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE CASCADE
);

CREATE INDEX idx_device_sessions_lookup ON device_sessions (device_id, revoked, expires_at);

CREATE TABLE conversations (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    title VARCHAR(150) NOT NULL,
    created_by_device_id BIGINT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_conversations_device FOREIGN KEY (created_by_device_id) REFERENCES devices (id) ON DELETE SET NULL
);

CREATE INDEX idx_conversations_updated_at ON conversations (updated_at DESC);

CREATE TABLE messages (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    conversation_id BIGINT NOT NULL,
    device_id BIGINT NULL,
    role VARCHAR(16) NOT NULL,
    content TEXT NOT NULL,
    language_tag VARCHAR(16) NULL,
    input_mode VARCHAR(16) NOT NULL DEFAULT 'TEXT',
    ai_provider VARCHAR(32) NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_messages_conversation FOREIGN KEY (conversation_id) REFERENCES conversations (id) ON DELETE CASCADE,
    CONSTRAINT fk_messages_device FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE SET NULL
);

CREATE INDEX idx_messages_conv_created ON messages (conversation_id, created_at ASC);
CREATE INDEX idx_messages_device_id ON messages (device_id);

CREATE TABLE assistant_settings (
    id BIGINT NOT NULL PRIMARY KEY,
    assistant_name VARCHAR(50) NOT NULL DEFAULT 'Jarvis',
    preferred_voice_lang VARCHAR(16) NOT NULL DEFAULT 'en-IN',
    voice_mode VARCHAR(24) NOT NULL DEFAULT 'CLICK_TO_TALK',
    auto_speak BOOLEAN NOT NULL DEFAULT TRUE,
    standby_timeout_sec INT NOT NULL DEFAULT 12,
    passcode_hash VARCHAR(100) NULL,
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6)
);

INSERT INTO assistant_settings (
    id,
    assistant_name,
    preferred_voice_lang,
    voice_mode,
    auto_speak,
    standby_timeout_sec,
    updated_at
) VALUES (
    1,
    'Jarvis',
    'en-IN',
    'CLICK_TO_TALK',
    TRUE,
    12,
    CURRENT_TIMESTAMP(6)
);
