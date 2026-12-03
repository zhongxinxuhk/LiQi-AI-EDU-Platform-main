-- P5 服务注册与监控：应用 → 服务契约 → 实例；健康双通道与分钟聚合 [TD-5.7]

CREATE TABLE IF NOT EXISTS sys_business_app (
  id         TEXT PRIMARY KEY,
  code       TEXT NOT NULL UNIQUE,
  name       TEXT NOT NULL,
  owner      TEXT,
  tier       TEXT,
  quota_json TEXT,
  enabled    INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  created_at TEXT NOT NULL
);

INSERT OR IGNORE INTO sys_business_app(id, code, name, owner, tier, created_at)
VALUES ('platform', 'platform', '平台底座', 'platform', 'PLATFORM', datetime('now'));

ALTER TABLE sys_service ADD COLUMN app_id TEXT;
ALTER TABLE sys_service ADD COLUMN domain TEXT;
ALTER TABLE sys_service ADD COLUMN tier TEXT;
ALTER TABLE sys_service ADD COLUMN owner TEXT;
ALTER TABLE sys_service ADD COLUMN git_sha TEXT;
ALTER TABLE sys_service ADD COLUMN build_time TEXT;
ALTER TABLE sys_service ADD COLUMN api_prefix TEXT;
ALTER TABLE sys_service ADD COLUMN openapi_url TEXT;
ALTER TABLE sys_service ADD COLUMN health_url TEXT;
ALTER TABLE sys_service ADD COLUMN metrics_url TEXT;
ALTER TABLE sys_service ADD COLUMN event_topics TEXT;
ALTER TABLE sys_service ADD COLUMN manifest_json TEXT;
ALTER TABLE sys_service ADD COLUMN drift_state TEXT NOT NULL DEFAULT 'UNKNOWN'
  CHECK (drift_state IN ('UNKNOWN','IN_SYNC','DRIFT'));
ALTER TABLE sys_service ADD COLUMN lifecycle TEXT NOT NULL DEFAULT 'ACTIVE'
  CHECK (lifecycle IN ('ACTIVE','BETA','DEPRECATED','RETIRED'));
ALTER TABLE sys_service ADD COLUMN registered_at TEXT;

UPDATE sys_service
SET app_id = (SELECT id FROM sys_business_app WHERE code = 'platform'),
    tier = COALESCE(tier, 'PLATFORM'),
    lifecycle = COALESCE(lifecycle, 'ACTIVE'),
    drift_state = CASE WHEN manifest_json IS NULL THEN 'DRIFT' ELSE 'IN_SYNC' END;

UPDATE sys_service
SET health_url = CASE
  WHEN endpoint IS NULL OR endpoint = '' THEN NULL
  WHEN health_path IS NULL OR health_path = '' THEN endpoint
  WHEN health_path LIKE '/%' THEN endpoint || health_path
  ELSE endpoint || '/' || health_path
END
WHERE health_url IS NULL;

CREATE TABLE IF NOT EXISTS sys_service_instance (
  id               TEXT PRIMARY KEY,
  service_id       TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  instance_key     TEXT NOT NULL,
  host             TEXT,
  port             INTEGER,
  zone             TEXT,
  version          TEXT,
  nacos_group      TEXT,
  started_at       TEXT,
  last_seen_at     TEXT,
  state            TEXT NOT NULL DEFAULT 'UP'
                   CHECK (state IN ('UP','DOWN','DRAINING')),
  health_url       TEXT,
  last_checked_at  TEXT,
  last_latency_ms  INTEGER,
  last_note        TEXT,
  last_seen_source TEXT NOT NULL DEFAULT 'PASSIVE'
                   CHECK (last_seen_source IN ('PASSIVE','ACTIVE','MANUAL')),
  created_at       TEXT NOT NULL,
  updated_at       TEXT NOT NULL,
  UNIQUE (service_id, instance_key)
);
CREATE INDEX IF NOT EXISTS ix_service_instance_service
  ON sys_service_instance(service_id, state);

CREATE TABLE IF NOT EXISTS sys_health_minute (
  service_id      TEXT NOT NULL,
  instance_key    TEXT NOT NULL,
  minute          TEXT NOT NULL,
  probes          INTEGER NOT NULL DEFAULT 0,
  failures        INTEGER NOT NULL DEFAULT 0,
  p95_latency_ms  INTEGER,
  latency_sum_ms  INTEGER NOT NULL DEFAULT 0,
  latency_max_ms  INTEGER,
  updated_at      TEXT NOT NULL,
  PRIMARY KEY (service_id, instance_key, minute)
);
CREATE INDEX IF NOT EXISTS ix_health_minute_minute
  ON sys_health_minute(minute);

CREATE TABLE IF NOT EXISTS sys_service_dependency (
  id                   TEXT PRIMARY KEY,
  service_id           TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  depends_on_service_id TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  kind                 TEXT NOT NULL DEFAULT 'HTTP',
  created_at           TEXT NOT NULL,
  UNIQUE (service_id, depends_on_service_id, kind)
);
CREATE INDEX IF NOT EXISTS ix_service_dependency_target
  ON sys_service_dependency(depends_on_service_id);

UPDATE sys_setting SET value = '13', updated_at = datetime('now')
WHERE key = 'schema.version';
