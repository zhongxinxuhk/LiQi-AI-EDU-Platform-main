CREATE TABLE IF NOT EXISTS iam_smtp_mail_config (
    id UUID PRIMARY KEY,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    host VARCHAR(255),
    port INTEGER NOT NULL DEFAULT 587,
    username VARCHAR(255),
    password TEXT,
    protocol VARCHAR(32) NOT NULL DEFAULT 'smtp',
    from_address VARCHAR(255),
    from_name VARCHAR(160),
    auth_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    starttls_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    ssl_enabled BOOLEAN NOT NULL DEFAULT FALSE,
    connection_timeout_ms INTEGER NOT NULL DEFAULT 5000,
    read_timeout_ms INTEGER NOT NULL DEFAULT 5000,
    write_timeout_ms INTEGER NOT NULL DEFAULT 5000,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE UNIQUE INDEX IF NOT EXISTS uk_iam_smtp_mail_config_singleton
    ON iam_smtp_mail_config ((TRUE));

CREATE TABLE IF NOT EXISTS iam_email_verification_code (
    id UUID PRIMARY KEY,
    email VARCHAR(255) NOT NULL,
    purpose VARCHAR(64) NOT NULL,
    code_hash VARCHAR(128) NOT NULL,
    code_salt VARCHAR(128) NOT NULL,
    attempts INTEGER NOT NULL DEFAULT 0,
    sent_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    expires_at TIMESTAMPTZ NOT NULL,
    consumed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_iam_email_verification_lookup
    ON iam_email_verification_code (email, purpose, sent_at DESC);

CREATE INDEX IF NOT EXISTS idx_iam_email_verification_expiry
    ON iam_email_verification_code (expires_at);
