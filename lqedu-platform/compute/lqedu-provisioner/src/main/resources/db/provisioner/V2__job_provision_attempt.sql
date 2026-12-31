-- P6 三服务串联与崩溃重启重放台账（ACR-27）[TD-6.4 / TD-6.5]
CREATE TABLE IF NOT EXISTS provisioner.job_attempt (
    job_id UUID PRIMARY KEY,
    attempt_id UUID NOT NULL,
    attempt_no INTEGER NOT NULL DEFAULT 1,
    user_id UUID NOT NULL,
    lab_id VARCHAR(160),
    image_id VARCHAR(200) NOT NULL,
    cpu_cores INTEGER NOT NULL DEFAULT 1,
    memory_mb INTEGER NOT NULL DEFAULT 1024,
    node_id VARCHAR(160),
    pool_id VARCHAR(160),
    status VARCHAR(32) NOT NULL,
    instance_id VARCHAR(200),
    workspace_url TEXT,
    last_error TEXT,
    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS idx_job_attempt_status
    ON provisioner.job_attempt (status, updated_at);
