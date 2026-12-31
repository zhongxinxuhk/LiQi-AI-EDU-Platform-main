-- 审计日志机构域多租户隔离字段
ALTER TABLE audit_log
    ADD COLUMN IF NOT EXISTS organization_id UUID;

CREATE INDEX IF NOT EXISTS idx_audit_log_org_created
    ON audit_log (organization_id, created_at DESC);
