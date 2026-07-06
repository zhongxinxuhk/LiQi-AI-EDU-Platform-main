CREATE TABLE IF NOT EXISTS audit_log (
    id UUID PRIMARY KEY,
    event_type VARCHAR(32) NOT NULL,
    actor_user_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    actor_role VARCHAR(32),
    actor_username VARCHAR(160),
    action VARCHAR(160) NOT NULL,
    target TEXT,
    method VARCHAR(16),
    path TEXT,
    status_code INTEGER,
    success BOOLEAN NOT NULL DEFAULT TRUE,
    ip_address VARCHAR(128),
    user_agent TEXT,
    detail TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_audit_log_created_at
    ON audit_log (created_at DESC);

CREATE INDEX IF NOT EXISTS idx_audit_log_actor_created_at
    ON audit_log (actor_user_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_audit_log_type_created_at
    ON audit_log (event_type, created_at DESC);
