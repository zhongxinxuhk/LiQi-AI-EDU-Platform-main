-- IAM 安全基线策略与登录防爆破锁定表
CREATE TABLE IF NOT EXISTS iam_security_policy (
    id VARCHAR(32) PRIMARY KEY,
    max_login_attempts INTEGER NOT NULL DEFAULT 5,
    lockout_minutes INTEGER NOT NULL DEFAULT 15,
    min_password_length INTEGER NOT NULL DEFAULT 8,
    require_strong_password BOOLEAN NOT NULL DEFAULT FALSE,
    session_timeout_minutes INTEGER NOT NULL DEFAULT 120,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO iam_security_policy (
    id, max_login_attempts, lockout_minutes, min_password_length, require_strong_password, session_timeout_minutes
) VALUES (
    'default', 5, 15, 8, FALSE, 120
) ON CONFLICT (id) DO NOTHING;

CREATE TABLE IF NOT EXISTS iam_login_lockout (
    username VARCHAR(120) PRIMARY KEY,
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    last_failed_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_iam_login_lockout_until
    ON iam_login_lockout (locked_until);
