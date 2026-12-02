-- P1 控制台增强：服务注册、任务标题、数据源连接字段、中间件凭据
CREATE TABLE IF NOT EXISTS sys_service (
  id             TEXT PRIMARY KEY,
  name           TEXT NOT NULL UNIQUE,
  endpoint       TEXT NOT NULL,
  protocol       TEXT NOT NULL DEFAULT 'HTTP'
                 CHECK (protocol IN ('HTTP','HTTPS','WS','WSS')),
  health_path    TEXT NOT NULL DEFAULT '/api/v1/ping',
  description    TEXT,
  enabled        INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state          TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (state IN ('UNKNOWN','UP','DOWN')),
  last_checked_at TEXT,
  last_note      TEXT,
  created_at     TEXT NOT NULL,
  updated_at     TEXT NOT NULL,
  version        INTEGER NOT NULL DEFAULT 0
);

ALTER TABLE sys_task ADD COLUMN title TEXT;

ALTER TABLE sys_datasource ADD COLUMN host TEXT;
ALTER TABLE sys_datasource ADD COLUMN port INTEGER;
ALTER TABLE sys_datasource ADD COLUMN database_name TEXT;
ALTER TABLE sys_datasource ADD COLUMN username TEXT;
ALTER TABLE sys_datasource ADD COLUMN password_cipher TEXT;

ALTER TABLE sys_infra ADD COLUMN secret_cipher TEXT;

UPDATE sys_setting SET value = '2', updated_at = datetime('now')
WHERE key = 'schema.version';