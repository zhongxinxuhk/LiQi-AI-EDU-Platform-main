-- P5 告警规则 / 事件 / SLO 定义 [TD-5.7 / UI-16]

CREATE TABLE IF NOT EXISTS sys_alert_rule (
  id              TEXT PRIMARY KEY,
  name            TEXT NOT NULL,
  service_code    TEXT,
  metric          TEXT NOT NULL
                  CHECK (metric IN ('INSTANCE_DOWN','SERVICE_DOWN','PROBE_FAILURE_RATE','P95_LATENCY')),
  comparator      TEXT NOT NULL DEFAULT '>='
                  CHECK (comparator IN ('>','>=')),
  threshold       REAL NOT NULL,
  window_minutes  INTEGER NOT NULL DEFAULT 5
                  CHECK (window_minutes BETWEEN 1 AND 1440),
  severity        TEXT NOT NULL DEFAULT 'WARNING'
                  CHECK (severity IN ('INFO','WARNING','CRITICAL')),
  enabled         INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  silence_until   TEXT,
  description     TEXT,
  created_at      TEXT NOT NULL,
  updated_at      TEXT NOT NULL,
  version         INTEGER NOT NULL DEFAULT 0
);
CREATE INDEX IF NOT EXISTS ix_alert_rule_enabled ON sys_alert_rule(enabled);

CREATE TABLE IF NOT EXISTS sys_alert_event (
  id             TEXT PRIMARY KEY,
  rule_id        TEXT NOT NULL REFERENCES sys_alert_rule(id) ON DELETE CASCADE,
  service_id     TEXT,
  service_code   TEXT NOT NULL,
  severity       TEXT NOT NULL,
  status         TEXT NOT NULL DEFAULT 'FIRING'
                 CHECK (status IN ('FIRING','ACKED','RESOLVED')),
  summary        TEXT NOT NULL,
  detail         TEXT,
  metric_value   REAL,
  dedup_key      TEXT NOT NULL,
  started_at     TEXT NOT NULL,
  last_seen_at   TEXT NOT NULL,
  acked_at       TEXT,
  acked_by       TEXT,
  silenced_until TEXT,
  resolved_at    TEXT,
  created_at     TEXT NOT NULL,
  updated_at     TEXT NOT NULL
);
-- 同一规则 + 服务只保留一条未恢复事件，恢复后再次触发会生成新的历史事件
CREATE UNIQUE INDEX IF NOT EXISTS ux_alert_event_active
  ON sys_alert_event(dedup_key) WHERE status <> 'RESOLVED';
CREATE INDEX IF NOT EXISTS ix_alert_event_status
  ON sys_alert_event(status, last_seen_at DESC);
CREATE INDEX IF NOT EXISTS ix_alert_event_service
  ON sys_alert_event(service_code, status);

CREATE TABLE IF NOT EXISTS sys_slo (
  id            TEXT PRIMARY KEY,
  service_code  TEXT NOT NULL,
  name          TEXT NOT NULL,
  metric        TEXT NOT NULL CHECK (metric IN ('AVAILABILITY','P95_LATENCY')),
  target        REAL NOT NULL CHECK (target > 0 AND target < 1),
  threshold_ms  INTEGER,
  window_days   INTEGER NOT NULL DEFAULT 30 CHECK (window_days BETWEEN 1 AND 365),
  enabled       INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  description   TEXT,
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL,
  version       INTEGER NOT NULL DEFAULT 0,
  CHECK ((metric = 'P95_LATENCY' AND threshold_ms IS NOT NULL AND threshold_ms > 0)
      OR (metric = 'AVAILABILITY'))
);
CREATE INDEX IF NOT EXISTS ix_slo_service ON sys_slo(service_code);

INSERT OR IGNORE INTO sys_alert_rule(
    id, name, service_code, metric, comparator, threshold, window_minutes, severity,
    enabled, silence_until, description, created_at, updated_at, version)
VALUES
  ('seed-instance-down', '实例离线', NULL, 'INSTANCE_DOWN', '>=', 1, 5, 'CRITICAL',
   1, NULL, '任一已上报实例状态为 DOWN 即触发；未上报实例的服务不参与', datetime('now'), datetime('now'), 0),
  ('seed-service-down', '服务不可用', NULL, 'SERVICE_DOWN', '>=', 1, 5, 'CRITICAL',
   1, NULL, '服务下所有实例均不可用时触发', datetime('now'), datetime('now'), 0),
  ('seed-probe-failure', '探测失败率过高', NULL, 'PROBE_FAILURE_RATE', '>=', 50, 15, 'WARNING',
   1, NULL, '最近窗口内主动探测失败占比达到阈值（百分比）', datetime('now'), datetime('now'), 0),
  ('seed-p95-latency', 'P95 时延过高', NULL, 'P95_LATENCY', '>=', 500, 15, 'WARNING',
   1, NULL, '最近窗口内 p95 探测时延达到阈值（毫秒）', datetime('now'), datetime('now'), 0);

INSERT OR IGNORE INTO sys_slo(
    id, service_code, name, metric, target, threshold_ms, window_days, enabled,
    description, created_at, updated_at, version)
VALUES
  ('seed-slo-console-api', 'console-api', '底座 API 可用性', 'AVAILABILITY', 0.999, NULL, 30, 1,
   '主动探测成功率，30 天滚动窗口', datetime('now'), datetime('now'), 0),
  ('seed-slo-iam', 'iam', 'IAM 可用性', 'AVAILABILITY', 0.999, NULL, 30, 1,
   '主动探测成功率，30 天滚动窗口', datetime('now'), datetime('now'), 0);

UPDATE sys_setting SET value = '14', updated_at = datetime('now')
WHERE key = 'schema.version';
