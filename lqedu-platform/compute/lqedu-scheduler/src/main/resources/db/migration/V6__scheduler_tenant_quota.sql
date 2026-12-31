-- 生产加固：租户算力配额隔离 + Outbox 重试/死信状态字段
ALTER TABLE sched.job ADD COLUMN IF NOT EXISTS organization_id UUID;

CREATE INDEX IF NOT EXISTS ix_sched_job_org_status
  ON sched.job(organization_id, status);

ALTER TABLE sched.job_outbox ADD COLUMN IF NOT EXISTS retry_count INTEGER NOT NULL DEFAULT 0;
ALTER TABLE sched.job_outbox ADD COLUMN IF NOT EXISTS last_error TEXT;

CREATE TABLE IF NOT EXISTS sched.tenant_quota (
  organization_id     UUID PRIMARY KEY,
  max_concurrent_jobs INTEGER NOT NULL DEFAULT 50 CHECK (max_concurrent_jobs > 0),
  max_gpu_count       INTEGER NOT NULL DEFAULT 8  CHECK (max_gpu_count >= 0),
  max_cpu_cores       INTEGER NOT NULL DEFAULT 128 CHECK (max_cpu_cores > 0),
  updated_at          TIMESTAMP WITH TIME ZONE NOT NULL
);
