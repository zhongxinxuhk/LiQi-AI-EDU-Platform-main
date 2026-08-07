CREATE TABLE IF NOT EXISTS app_user (
    id UUID PRIMARY KEY,
    username VARCHAR(120) NOT NULL UNIQUE,
    password_hash VARCHAR(255),
    password_salt VARCHAR(128),
    password_algo VARCHAR(64),
    password_subject VARCHAR(160),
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

CREATE TABLE IF NOT EXISTS external_identity (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    provider VARCHAR(64) NOT NULL,
    external_subject_id VARCHAR(200) NOT NULL,
    provider_user_id VARCHAR(200),
    open_id VARCHAR(200),
    union_id VARCHAR(200),
    tenant_key VARCHAR(160),
    employee_no VARCHAR(120),
    display_label VARCHAR(200),
    raw_profile JSONB,
    status VARCHAR(32) NOT NULL DEFAULT 'BOUND',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (provider, external_subject_id)
);

CREATE INDEX IF NOT EXISTS idx_external_identity_user_provider
    ON external_identity (user_id, provider);

CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_provider_user_id
    ON external_identity (provider, provider_user_id)
    WHERE provider_user_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_provider_open_id
    ON external_identity (provider, open_id)
    WHERE open_id IS NOT NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_provider_union_id
    ON external_identity (provider, union_id)
    WHERE union_id IS NOT NULL;

CREATE TABLE IF NOT EXISTS app_user_profile (
    user_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    identity_number VARCHAR(120),
    school_name TEXT,
    college_name TEXT,
    major_name TEXT,
    active_identity_id VARCHAR(120) NOT NULL DEFAULT 'profile',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_app_user_profile_active_identity
    ON app_user_profile (active_identity_id);

CREATE TABLE IF NOT EXISTS external_identity_profile (
    identity_id UUID PRIMARY KEY REFERENCES external_identity(id) ON DELETE CASCADE,
    identity_number VARCHAR(120),
    school_name TEXT,
    college_name TEXT,
    major_name TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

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

INSERT INTO app_user (
    id, username, password_hash, password_salt, password_algo, password_subject,
    display_name_zh, display_name_en, status
) VALUES (
    '00000000-0000-0000-0000-000000000001',
    'admin',
    '$2a$12$zwBh6mqTPZg3rX4vvMeNMO4wk4HRvBe.2pcwk4KAKJhiXFrYgQkx2',
    '846a8e268bd762a62b03311dd5b760d35ff294d264a83a2ef64c2459bd4b7d7f',
    'SM3-HARDENED-BCRYPT-V1',
    'admin',
    '系统管理员',
    'Administrator',
    'ACTIVE'
) ON CONFLICT (username) DO NOTHING;

INSERT INTO app_user_role (user_id, role)
VALUES
    ('00000000-0000-0000-0000-000000000001', 'student'),
    ('00000000-0000-0000-0000-000000000001', 'teacher'),
    ('00000000-0000-0000-0000-000000000001', 'admin')
ON CONFLICT (user_id, role) DO NOTHING;

INSERT INTO external_identity (
    id, user_id, provider, external_subject_id, provider_user_id, open_id,
    union_id, tenant_key, employee_no, display_label, raw_profile, created_at, updated_at
)
SELECT (
           substr(md5('feishu:' || COALESCE(open_id, feishu_user_id, user_id::text)), 1, 8) || '-' ||
           substr(md5('feishu:' || COALESCE(open_id, feishu_user_id, user_id::text)), 9, 4) || '-' ||
           substr(md5('feishu:' || COALESCE(open_id, feishu_user_id, user_id::text)), 13, 4) || '-' ||
           substr(md5('feishu:' || COALESCE(open_id, feishu_user_id, user_id::text)), 17, 4) || '-' ||
           substr(md5('feishu:' || COALESCE(open_id, feishu_user_id, user_id::text)), 21, 12)
       )::uuid,
       user_id,
       'feishu',
       COALESCE(open_id, feishu_user_id, user_id::text),
       feishu_user_id,
       open_id,
       union_id,
       tenant_key,
       employee_no,
       '飞书',
       raw_profile,
       created_at,
       updated_at
  FROM feishu_identity
 WHERE COALESCE(open_id, feishu_user_id) IS NOT NULL
ON CONFLICT (provider, external_subject_id) DO UPDATE
   SET user_id = EXCLUDED.user_id,
       provider_user_id = EXCLUDED.provider_user_id,
       open_id = EXCLUDED.open_id,
       union_id = EXCLUDED.union_id,
       tenant_key = EXCLUDED.tenant_key,
       employee_no = EXCLUDED.employee_no,
       display_label = EXCLUDED.display_label,
       raw_profile = EXCLUDED.raw_profile,
       updated_at = NOW();
