-- 控制台组织/身份源快照 [TD-7.4.2 / TD-10.3]
-- 控制台是配置主数据源；IAM 只保存最近一次成功推送的运行期快照。

CREATE TABLE IF NOT EXISTS iam_setting (
    setting_key VARCHAR(120) PRIMARY KEY,
    setting_value TEXT NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS iam_organization (
    id                         UUID PRIMARY KEY,
    channel_id                 VARCHAR(160) UNIQUE,
    code                       VARCHAR(80) NOT NULL UNIQUE,
    name                       VARCHAR(200) NOT NULL,
    short_name                 VARCHAR(120),
    unified_social_credit_code VARCHAR(64) UNIQUE,
    status                     VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                               CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
    created_at                 TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at                 TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS iam_organization_domain (
    id              UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
    domain          VARCHAR(255) NOT NULL UNIQUE,
    is_primary      BOOLEAN NOT NULL DEFAULT FALSE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS ix_iam_organization_domain_org
    ON iam_organization_domain(organization_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_iam_organization_domain_primary
    ON iam_organization_domain(organization_id)
    WHERE is_primary;

CREATE TABLE IF NOT EXISTS iam_org_idp (
    id              UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
    channel_id      VARCHAR(160) UNIQUE,
    name            VARCHAR(160) NOT NULL,
    type            VARCHAR(32) NOT NULL
                    CHECK (type IN ('FEISHU','WECOM','CAS','OIDC','SAML','LDAP')),
    mode            VARCHAR(16) NOT NULL DEFAULT 'REDIRECT'
                    CHECK (mode IN ('REDIRECT','FORM')),
    endpoint        TEXT,
    client_id       VARCHAR(200),
    secret_cipher   TEXT,
    config_json     JSONB,
    priority        SMALLINT NOT NULL DEFAULT 100 CHECK (priority >= 0),
    is_default      BOOLEAN NOT NULL DEFAULT FALSE,
    enabled         BOOLEAN NOT NULL DEFAULT TRUE,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (organization_id, name)
);

CREATE INDEX IF NOT EXISTS ix_iam_org_idp_org_priority
    ON iam_org_idp(organization_id, priority, id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_iam_org_idp_default
    ON iam_org_idp(organization_id)
    WHERE is_default AND enabled;

CREATE TABLE IF NOT EXISTS iam_org_sync (
    id        SMALLINT PRIMARY KEY CHECK (id = 1),
    synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);