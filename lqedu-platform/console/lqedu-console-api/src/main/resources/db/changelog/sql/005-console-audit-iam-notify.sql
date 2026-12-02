-- IAM 渠道：飞书、企业微信、LDAP、OIDC、SAML 等身份接入配置
CREATE TABLE IF NOT EXISTS sys_iam_channel (
  id            TEXT PRIMARY KEY,
  name          TEXT NOT NULL UNIQUE,
  type          TEXT NOT NULL CHECK (type IN ('FEISHU','WECOM','LDAP','OIDC','SAML')),
  scene         TEXT NOT NULL DEFAULT 'LOGIN',
  endpoint      TEXT,
  client_id     TEXT,
  secret_cipher TEXT,
  enabled       INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state         TEXT NOT NULL DEFAULT 'UNKNOWN'
                CHECK (state IN ('UNKNOWN','READY','DISABLED')),
  last_note     TEXT,
  last_checked_at TEXT,
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL,
  version       INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS ix_iam_channel_type ON sys_iam_channel(type, enabled);

-- 通知渠道：飞书 WebHook 或 SMTP 邮件账号
CREATE TABLE IF NOT EXISTS sys_notify_channel (
  id                    TEXT PRIMARY KEY,
  name                  TEXT NOT NULL UNIQUE,
  type                  TEXT NOT NULL CHECK (type IN ('FEISHU_WEBHOOK','EMAIL')),
  scene                 TEXT NOT NULL DEFAULT 'GENERAL',
  enabled               INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  webhook_cipher        TEXT,
  smtp_host             TEXT,
  smtp_port             INTEGER,
  smtp_username         TEXT,
  smtp_password_cipher  TEXT,
  from_address          TEXT,
  from_name             TEXT,
  ssl_enabled           INTEGER NOT NULL DEFAULT 1 CHECK (ssl_enabled IN (0,1)),
  starttls_enabled      INTEGER NOT NULL DEFAULT 0 CHECK (starttls_enabled IN (0,1)),
  daily_limit           INTEGER NOT NULL DEFAULT 400,
  sent_today            INTEGER NOT NULL DEFAULT 0,
  priority              INTEGER NOT NULL DEFAULT 100,
  state                 TEXT NOT NULL DEFAULT 'READY'
                        CHECK (state IN ('UNKNOWN','READY','DISABLED')),
  last_note             TEXT,
  last_checked_at       TEXT,
  created_at            TEXT NOT NULL,
  updated_at            TEXT NOT NULL,
  version               INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS ix_notify_channel_type ON sys_notify_channel(type, enabled);

-- 通知渠道与服务绑定：同一服务的多个 EMAIL 渠道自动组成邮件资源池
CREATE TABLE IF NOT EXISTS sys_notify_binding (
  id         TEXT PRIMARY KEY,
  channel_id TEXT NOT NULL REFERENCES sys_notify_channel(id) ON DELETE CASCADE,
  service_id TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  created_at TEXT NOT NULL,
  UNIQUE (channel_id, service_id)
);

CREATE INDEX IF NOT EXISTS ix_notify_binding_service ON sys_notify_binding(service_id);
CREATE INDEX IF NOT EXISTS ix_notify_binding_channel ON sys_notify_binding(channel_id);

UPDATE sys_setting SET value = '5', updated_at = datetime('now')
WHERE key = 'schema.version';