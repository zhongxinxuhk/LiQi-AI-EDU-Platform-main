-- 底座最小可用 schema（TD §10.2 子集：P1 范围）
CREATE TABLE IF NOT EXISTS sys_setting (
  key         TEXT PRIMARY KEY,
  value       TEXT,
  updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_admin (
  id            TEXT PRIMARY KEY,
  username      TEXT NOT NULL UNIQUE,
  password_hash TEXT NOT NULL,
  totp_secret   TEXT,
  enabled       INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  locked_until  TEXT,
  failed_count  INTEGER NOT NULL DEFAULT 0,
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL,
  version       INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sys_admin_role (
  admin_id TEXT NOT NULL REFERENCES sys_admin(id) ON DELETE CASCADE,
  role     TEXT NOT NULL,
  PRIMARY KEY (admin_id, role)
);

CREATE TABLE IF NOT EXISTS sys_secret (
  id          TEXT PRIMARY KEY,
  cipher_text TEXT NOT NULL,
  key_version INTEGER NOT NULL,
  aad         TEXT NOT NULL,
  created_at  TEXT NOT NULL,
  rotated_at  TEXT
);

CREATE TABLE IF NOT EXISTS sys_datasource (
  id               TEXT PRIMARY KEY,
  name             TEXT NOT NULL UNIQUE,
  role             TEXT NOT NULL CHECK (role IN ('BUSINESS','LOG','SCHED','OBSERVABILITY')),
  engine           TEXT NOT NULL CHECK (engine IN ('POSTGRESQL','KINGBASE','MYSQL','CLICKHOUSE')),
  state            TEXT NOT NULL DEFAULT 'DRAFT'
                   CHECK (state IN ('DRAFT','ACTIVE','DISABLED','FAULT','MAINTENANCE')),
  locked           INTEGER NOT NULL DEFAULT 0 CHECK (locked IN (0,1)),
  locked_at        TEXT,
  locked_by        TEXT,
  lock_reason      TEXT,
  default_schema   TEXT,
  pool_min         INTEGER NOT NULL DEFAULT 2,
  pool_max         INTEGER NOT NULL DEFAULT 20,
  pool_timeout_ms  INTEGER NOT NULL DEFAULT 5000,
  read_write_split INTEGER NOT NULL DEFAULT 0 CHECK (read_write_split IN (0,1)),
  charset          TEXT,
  timezone         TEXT NOT NULL DEFAULT 'Asia/Shanghai',
  last_tested_at   TEXT,
  last_test_ok     INTEGER,
  last_test_note   TEXT,
  created_by       TEXT NOT NULL,
  created_at       TEXT NOT NULL,
  updated_at       TEXT NOT NULL,
  version          INTEGER NOT NULL DEFAULT 0,
  CHECK (engine <> 'CLICKHOUSE' OR role = 'LOG')
);

CREATE TABLE IF NOT EXISTS sys_datasource_node (
  id            TEXT PRIMARY KEY,
  datasource_id TEXT NOT NULL REFERENCES sys_datasource(id) ON DELETE CASCADE,
  role          TEXT NOT NULL CHECK (role IN ('PRIMARY','STANDBY')),
  host          TEXT NOT NULL,
  port          INTEGER NOT NULL,
  database_name TEXT NOT NULL,
  username      TEXT NOT NULL,
  secret_id     TEXT NOT NULL REFERENCES sys_secret(id),
  extra_params  TEXT,
  weight        INTEGER NOT NULL DEFAULT 100,
  enabled       INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state         TEXT NOT NULL DEFAULT 'UNKNOWN'
                CHECK (state IN ('UNKNOWN','UP','DOWN','MAINTENANCE')),
  lag_seconds   REAL,
  last_seen_at  TEXT,
  created_at    TEXT NOT NULL,
  updated_at    TEXT NOT NULL,
  version       INTEGER NOT NULL DEFAULT 0
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_ds_node_primary
  ON sys_datasource_node(datasource_id)
  WHERE role = 'PRIMARY' AND enabled = 1;

CREATE TABLE IF NOT EXISTS sys_datasource_binding (
  id               TEXT PRIMARY KEY,
  datasource_id    TEXT NOT NULL REFERENCES sys_datasource(id) ON DELETE RESTRICT,
  service_code     TEXT NOT NULL,
  schema_name      TEXT NOT NULL,
  read_write_split INTEGER NOT NULL DEFAULT 0,
  created_at       TEXT NOT NULL,
  UNIQUE (service_code, datasource_id)
);

CREATE TABLE IF NOT EXISTS sys_replication (
  id            TEXT PRIMARY KEY,
  datasource_id TEXT NOT NULL REFERENCES sys_datasource(id) ON DELETE CASCADE,
  mode          TEXT NOT NULL
                CHECK (mode IN ('NATIVE_STREAMING','GTID','REPLICATED_TABLE','EXTERNAL_PATRONI')),
  config_json   TEXT NOT NULL,
  script_text   TEXT,
  state         TEXT NOT NULL DEFAULT 'UNKNOWN'
                CHECK (state IN ('UNKNOWN','HEALTHY','LAGGING','BROKEN')),
  lag_seconds   REAL,
  checked_at    TEXT,
  updated_at    TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_datasource_change (
  id            TEXT PRIMARY KEY,
  datasource_id TEXT NOT NULL REFERENCES sys_datasource(id),
  kind          TEXT NOT NULL
                CHECK (kind IN ('SWITCH_ENGINE','ADD_STANDBY','PROMOTE','MIGRATE','PARAM')),
  from_snapshot TEXT,
  to_snapshot   TEXT,
  plan_json     TEXT,
  state         TEXT NOT NULL DEFAULT 'PENDING'
                CHECK (state IN ('PENDING','APPROVED','REJECTED','RUNNING','DONE','FAILED','ROLLED_BACK')),
  requested_by  TEXT NOT NULL,
  approved_by   TEXT,
  reason        TEXT NOT NULL,
  cooldown_until TEXT,
  created_at    TEXT NOT NULL,
  approved_at   TEXT,
  executed_at   TEXT,
  finished_at   TEXT
);

CREATE TABLE IF NOT EXISTS sys_infra (
  id              TEXT PRIMARY KEY,
  kind            TEXT NOT NULL CHECK (kind IN ('REDIS','RABBITMQ','OPENSTACK','PVE','S3')),
  name            TEXT NOT NULL UNIQUE,
  endpoint        TEXT NOT NULL,
  params_json     TEXT,
  username        TEXT,
  secret_id       TEXT REFERENCES sys_secret(id),
  verify_tls      INTEGER NOT NULL DEFAULT 1 CHECK (verify_tls IN (0,1)),
  enabled         INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state           TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (state IN ('UNKNOWN','UP','DOWN')),
  last_checked_at TEXT,
  last_note       TEXT,
  created_at      TEXT NOT NULL,
  updated_at      TEXT NOT NULL,
  version         INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sys_task_queue (
  code        TEXT PRIMARY KEY,
  concurrency INTEGER NOT NULL DEFAULT 2,
  enabled     INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  paused      INTEGER NOT NULL DEFAULT 0 CHECK (paused IN (0,1)),
  updated_at  TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_task (
  id               TEXT PRIMARY KEY,
  queue_code       TEXT NOT NULL REFERENCES sys_task_queue(code),
  type             TEXT NOT NULL,
  state            TEXT NOT NULL DEFAULT 'QUEUED'
                   CHECK (state IN ('QUEUED','RUNNING','PAUSED','BLOCKED','SUCCEEDED','FAILED','CANCELED')),
  priority         INTEGER NOT NULL DEFAULT 100,
  payload_json     TEXT,
  idempotency_key  TEXT UNIQUE,
  progress_current INTEGER NOT NULL DEFAULT 0,
  progress_total   INTEGER NOT NULL DEFAULT 0,
  message          TEXT,
  attempts         INTEGER NOT NULL DEFAULT 0,
  max_attempts     INTEGER NOT NULL DEFAULT 3,
  timeout_seconds  INTEGER NOT NULL DEFAULT 3600,
  pause_requested  INTEGER NOT NULL DEFAULT 0 CHECK (pause_requested IN (0,1)),
  cancel_requested INTEGER NOT NULL DEFAULT 0 CHECK (cancel_requested IN (0,1)),
  lease_owner      TEXT,
  lease_until      TEXT,
  scheduled_at     TEXT NOT NULL,
  started_at       TEXT,
  finished_at      TEXT,
  error_detail     TEXT,
  created_by       TEXT,
  created_at       TEXT NOT NULL,
  updated_at       TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS ix_task_dispatch ON sys_task(state, queue_code, priority, scheduled_at);

CREATE TABLE IF NOT EXISTS sys_task_checkpoint (
  task_id     TEXT NOT NULL REFERENCES sys_task(id) ON DELETE CASCADE,
  seq         INTEGER NOT NULL,
  cursor_json TEXT NOT NULL,
  created_at  TEXT NOT NULL,
  PRIMARY KEY (task_id, seq)
);

CREATE TABLE IF NOT EXISTS sys_task_event (
  id         TEXT PRIMARY KEY,
  task_id    TEXT NOT NULL REFERENCES sys_task(id) ON DELETE CASCADE,
  from_state TEXT,
  to_state   TEXT NOT NULL,
  actor      TEXT,
  message    TEXT,
  at         TEXT NOT NULL
);

CREATE TABLE IF NOT EXISTS sys_operation_log (
  id          TEXT PRIMARY KEY,
  actor       TEXT NOT NULL,
  action      TEXT NOT NULL,
  target_type TEXT NOT NULL,
  target_id   TEXT,
  before_json TEXT,
  after_json  TEXT,
  ip          TEXT,
  request_id  TEXT,
  created_at  TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS ix_oplog_time ON sys_operation_log(created_at);
