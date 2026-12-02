-- 身份供应商类型扩展：支持通用 OAuth2；首次初始化时提供一个可用的默认组织。
-- SQLite 不支持修改 CHECK，按官方建议重建表并保留原数据。

ALTER TABLE sys_org_idp RENAME TO sys_org_idp_legacy;

CREATE TABLE sys_org_idp (
  id              TEXT PRIMARY KEY,
  organization_id TEXT NOT NULL REFERENCES sys_organization(id) ON DELETE CASCADE,
  name            TEXT NOT NULL,
  type            TEXT NOT NULL
                  CHECK (type IN ('FEISHU','WECOM','TODAY_CAMPUS','CAS','OAUTH2','OIDC','SAML','LDAP')),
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

INSERT INTO sys_org_idp(
  id, organization_id, name, type, mode, endpoint, client_id, secret_cipher,
  config_json, priority, is_default, enabled, state, sync_state, sync_note,
  synced_at, last_note, last_checked_at, created_at, updated_at, version
)
SELECT
  id, organization_id, name, type, mode, endpoint, client_id, secret_cipher,
  config_json, priority, is_default, enabled, state, sync_state, sync_note,
  synced_at, last_note, last_checked_at, created_at, updated_at, version
FROM sys_org_idp_legacy;

DROP TABLE sys_org_idp_legacy;

CREATE INDEX ix_sys_org_idp_org_priority
  ON sys_org_idp(organization_id, priority, id);
CREATE UNIQUE INDEX uk_sys_org_idp_default
  ON sys_org_idp(organization_id)
  WHERE is_default = 1 AND enabled = 1;

-- 空库初始化一个默认组织，保证身份供应商页面首次打开即可接入配置。
INSERT INTO sys_organization(
  id, code, name, short_name, unified_social_credit_code, status,
  created_at, updated_at, version
)
SELECT
  '00000000-0000-0000-0000-000000000001',
  'default',
  '默认组织',
  '默认',
  NULL,
  'ACTIVE',
  datetime('now'),
  datetime('now'),
  0
WHERE NOT EXISTS (SELECT 1 FROM sys_organization);

UPDATE sys_setting SET value = '9', updated_at = datetime('now')
WHERE key = 'schema.version';