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
