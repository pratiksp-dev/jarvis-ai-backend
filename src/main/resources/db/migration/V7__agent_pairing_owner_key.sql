-- TEJAS Relay M3: Track explicit owner scope on Windows agent pairings for cross-device/user isolation.

ALTER TABLE agent_pairings
    ADD COLUMN owner_key VARCHAR(64) NOT NULL DEFAULT 'local-owner';

CREATE INDEX idx_agent_pairings_owner_revoked ON agent_pairings (owner_key, revoked);
