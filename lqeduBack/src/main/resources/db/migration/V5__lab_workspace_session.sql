CREATE TABLE IF NOT EXISTS lab_workspace_session (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    lab_id VARCHAR(160) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'STARTING',
    proxy_base_path TEXT NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    last_seen_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    UNIQUE (user_id, lab_id)
);

CREATE INDEX IF NOT EXISTS idx_lab_workspace_session_user
    ON lab_workspace_session (user_id, updated_at DESC);

CREATE INDEX IF NOT EXISTS idx_lab_workspace_session_status_expires
    ON lab_workspace_session (status, expires_at);
