-- 组织、组织域名、组织身份源：控制台配置面主数据
-- 旧 sys_iam_channel 保留为迁移来源，本 changeset 不自动猜测旧渠道归属。

CREATE TABLE IF NOT EXISTS sys_organization (
  id                         TEXT PRIMARY KEY,
  code                       TEXT NOT NULL UNIQUE,
  name                       TEXT NOT NULL,
  short_name                 TEXT,
  unified_social_credit_code TEXT UNIQUE,
  status                     TEXT NOT NULL DEFAULT 'ACTIVE'
                             CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
  created_at                 TEXT NOT NULL,
  updated_at                 TEXT NOT NULL,
  version                    INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sys_organization_domain (
  id              TEXT PRIMARY KEY,
  organization_id TEXT NOT NULL REFERENCES sys_organization(id) ON DELETE CASCADE,
  domain          TEXT NOT NULL UNIQUE,
  is_primary      INTEGER NOT NULL DEFAULT 0 CHECK (is_primary IN (0,1)),
  created_at      TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS ix_sys_organization_domain_org
  ON sys_organization_domain(organization_id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_organization_domain_primary
  ON sys_organization_domain(organization_id)
  WHERE is_primary = 1;

CREATE TABLE IF NOT EXISTS sys_org_idp (
  id              TEXT PRIMARY KEY,
  organization_id TEXT NOT NULL REFERENCES sys_organization(id) ON DELETE CASCADE,
  name            TEXT NOT NULL,
  type            TEXT NOT NULL
                  CHECK (type IN ('FEISHU','WECOM','CAS','OIDC','SAML','LDAP')),
  mode            TEXT NOT NULL DEFAULT 'REDIRECT'
                  CHECK (mode IN ('REDIRECT','FORM')),
  endpoint        TEXT,
  client_id       TEXT,
  secret_cipher   TEXT,
  config_json     TEXT,
  priority        INTEGER NOT NULL DEFAULT 100 CHECK (priority >= 0),
  is_default      INTEGER NOT NULL DEFAULT 0 CHECK (is_default IN (0,1)),
  enabled         INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state           TEXT NOT NULL DEFAULT 'UNKNOWN'
                  CHECK (state IN ('UNKNOWN','READY','DISABLED')),
  sync_state      TEXT NOT NULL DEFAULT 'PENDING'
                  CHECK (sync_state IN ('PENDING','SYNCED','FAILED')),
  sync_note       TEXT,
  synced_at       TEXT,
  last_note       TEXT,
  last_checked_at TEXT,
  created_at      TEXT NOT NULL,
  updated_at      TEXT NOT NULL,
  version         INTEGER NOT NULL DEFAULT 0,
  UNIQUE (organization_id, name)
);

CREATE INDEX IF NOT EXISTS ix_sys_org_idp_org_priority
  ON sys_org_idp(organization_id, priority, id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_org_idp_default
  ON sys_org_idp(organization_id)
  WHERE is_default = 1 AND enabled = 1;

UPDATE sys_setting SET value = '7', updated_at = datetime('now')
WHERE key = 'schema.version';