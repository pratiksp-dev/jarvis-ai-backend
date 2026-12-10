-- TEJAS FM2: Persistent user-controlled long-term memory with ownership, categories, and source tracking.

CREATE TABLE memories (
    id BIGINT NOT NULL AUTO_INCREMENT PRIMARY KEY,
    owner_key VARCHAR(64) NOT NULL DEFAULT 'local-owner',
    category VARCHAR(32) NOT NULL,
    content TEXT NOT NULL,
    source_type VARCHAR(32) NOT NULL,
    source_conversation_id BIGINT NULL,
    device_id BIGINT NULL,
    created_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    updated_at TIMESTAMP(6) NOT NULL DEFAULT CURRENT_TIMESTAMP(6),
    CONSTRAINT fk_memories_conversation FOREIGN KEY (source_conversation_id) REFERENCES conversations (id) ON DELETE SET NULL,
    CONSTRAINT fk_memories_device FOREIGN KEY (device_id) REFERENCES devices (id) ON DELETE SET NULL
);

CREATE INDEX idx_memories_owner_category ON memories (owner_key, category, updated_at DESC);
