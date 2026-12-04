CREATE TABLE IF NOT EXISTS provisioner.workspace_runtime (
    session_id UUID PRIMARY KEY,
    provider VARCHAR(32) NOT NULL,
    instance_id VARCHAR(200),
    endpoint_host VARCHAR(200),
    endpoint_port INTEGER,
    base_path TEXT NOT NULL,
    status VARCHAR(32) NOT NULL,
    last_error TEXT,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_workspace_runtime_expiry
    ON provisioner.workspace_runtime (status, expires_at);
