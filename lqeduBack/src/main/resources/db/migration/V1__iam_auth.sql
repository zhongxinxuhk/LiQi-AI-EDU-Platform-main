CREATE TABLE IF NOT EXISTS app_user (
    id UUID PRIMARY KEY,
    username VARCHAR(120) NOT NULL UNIQUE,
    password_hash VARCHAR(255),
    password_salt VARCHAR(128),
    password_algo VARCHAR(64),
    display_name_zh VARCHAR(120),
    display_name_en VARCHAR(120),
    avatar_url TEXT,
    mobile VARCHAR(64),
    email VARCHAR(180),
    department_info TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS app_user_role (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role VARCHAR(32) NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, role)
);

CREATE TABLE IF NOT EXISTS iam_idp_provider_config (
    id UUID PRIMARY KEY,
    provider VARCHAR(64) NOT NULL UNIQUE,
    enabled BOOLEAN NOT NULL DEFAULT FALSE,
    app_id VARCHAR(160),
    app_secret TEXT,
    scopes TEXT,
    redirect_uri TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS feishu_identity (
    user_id UUID NOT NULL UNIQUE REFERENCES app_user(id) ON DELETE CASCADE,
    open_id VARCHAR(160) UNIQUE,
    union_id VARCHAR(160),
    feishu_user_id VARCHAR(160),
    tenant_key VARCHAR(160),
    employee_no VARCHAR(120),
    raw_profile JSONB,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

INSERT INTO app_user (
    id, username, password_hash, password_salt, password_algo,
    display_name_zh, display_name_en, status
) VALUES (
    '00000000-0000-0000-0000-000000000001',
    'admin',
    '$2a$12$zwBh6mqTPZg3rX4vvMeNMO4wk4HRvBe.2pcwk4KAKJhiXFrYgQkx2',
    '846a8e268bd762a62b03311dd5b760d35ff294d264a83a2ef64c2459bd4b7d7f',
    'SM3-HARDENED-BCRYPT-V1',
    '系统管理员',
    'Administrator',
    'ACTIVE'
) ON CONFLICT (username) DO NOTHING;

INSERT INTO app_user_role (user_id, role)
VALUES ('00000000-0000-0000-0000-000000000001', 'admin')
ON CONFLICT (user_id, role) DO NOTHING;
