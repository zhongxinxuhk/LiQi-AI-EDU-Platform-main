-- 底座高级能力：本地日志兜底、算力池、加速卡 κ 当量模型与在线备份台账（TD §5.2.4 / §5.3.9 / §6.2 / UI-11,12,18）
CREATE TABLE IF NOT EXISTS sys_log_event (
  id         TEXT PRIMARY KEY,
  ts         TEXT NOT NULL,
  level      TEXT NOT NULL,
  service    TEXT NOT NULL,
  instance   TEXT,
  trace_id   TEXT,
  span_id    TEXT,
  user_id    TEXT,
  action     TEXT,
  message    TEXT NOT NULL,
  attrs_json TEXT,
  created_at TEXT NOT NULL
);

CREATE INDEX IF NOT EXISTS ix_sys_log_event_ts ON sys_log_event(ts DESC);

CREATE TABLE IF NOT EXISTS sys_compute_pool (
  id                    TEXT PRIMARY KEY,
  code                  TEXT NOT NULL UNIQUE,
  name                  TEXT NOT NULL UNIQUE,
  pool_type             TEXT NOT NULL DEFAULT 'TEACHING'
                        CHECK (pool_type IN ('TEACHING','RESEARCH','SHARED')),
  infra_id              TEXT REFERENCES sys_infra(id) ON DELETE SET NULL,
  reserved_ratio        REAL NOT NULL DEFAULT 0.30,
  borrow_threshold      REAL NOT NULL DEFAULT 0.80,
  max_borrow_minutes    INTEGER NOT NULL DEFAULT 120,
  preempt_enabled       INTEGER NOT NULL DEFAULT 1 CHECK (preempt_enabled IN (0,1)),
  enabled               INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  description           TEXT,
  created_at            TEXT NOT NULL,
  updated_at            TEXT NOT NULL,
  version               INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sys_gpu_model (
  id                TEXT PRIMARY KEY,
  model_code        TEXT NOT NULL UNIQUE,
  name              TEXT NOT NULL,
  vendor            TEXT NOT NULL DEFAULT 'NVIDIA',
  fp16_tflops       REAL NOT NULL,
  vram_gb           REAL NOT NULL,
  bandwidth_gbps    REAL NOT NULL,
  alpha             REAL NOT NULL DEFAULT 0.45,
  beta              REAL NOT NULL DEFAULT 0.35,
  gamma             REAL NOT NULL DEFAULT 0.20,
  is_baseline       INTEGER NOT NULL DEFAULT 0 CHECK (is_baseline IN (0,1)),
  kappa             REAL NOT NULL DEFAULT 1.0,
  enabled           INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  created_at        TEXT NOT NULL,
  updated_at        TEXT NOT NULL,
  version           INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sys_backup_record (
  id              TEXT PRIMARY KEY,
  file_name       TEXT NOT NULL,
  file_path       TEXT NOT NULL,
  size_bytes      INTEGER NOT NULL DEFAULT 0,
  sha256          TEXT,
  integrity_check TEXT NOT NULL DEFAULT 'ok',
  state           TEXT NOT NULL DEFAULT 'SUCCEEDED'
                  CHECK (state IN ('RUNNING','SUCCEEDED','FAILED')),
  note            TEXT,
  created_by      TEXT NOT NULL,
  created_at      TEXT NOT NULL
);

-- 预置默认算力池与典型加速卡型号（含基准型号 A100-80G）
INSERT OR IGNORE INTO sys_compute_pool(id, code, name, pool_type, reserved_ratio, borrow_threshold, max_borrow_minutes, preempt_enabled, enabled, description, created_at, updated_at, version)
VALUES
  ('pool-teaching', 'teaching-default', '教学实训默认算力池', 'TEACHING', 0.40, 0.85, 90, 1, 1, '优先保障课堂实验与作业评测', datetime('now'), datetime('now'), 0),
  ('pool-research', 'research-default', '科研训练弹性算力池', 'RESEARCH', 0.20, 0.75, 240, 1, 1, '支持跨池借用与检查点抢占', datetime('now'), datetime('now'), 0);

INSERT OR IGNORE INTO sys_gpu_model(id, model_code, name, vendor, fp16_tflops, vram_gb, bandwidth_gbps, alpha, beta, gamma, is_baseline, kappa, enabled, created_at, updated_at, version)
VALUES
  ('gpu-a100-80g', 'A100-80G', 'NVIDIA A100 80GB SXM', 'NVIDIA', 312.0, 80.0, 2039.0, 0.45, 0.35, 0.20, 1, 1.0, 1, datetime('now'), datetime('now'), 0),
  ('gpu-l40s', 'L40S-48G', 'NVIDIA L40S 48GB', 'NVIDIA', 362.0, 48.0, 864.0, 0.45, 0.35, 0.20, 0, 0.8168, 1, datetime('now'), datetime('now'), 0),
  ('gpu-4090', 'RTX-4090', 'NVIDIA RTX 4090 24GB', 'NVIDIA', 165.2, 24.0, 1008.0, 0.45, 0.35, 0.20, 0, 0.4421, 1, datetime('now'), datetime('now'), 0),
  ('gpu-910b', 'ASCEND-910B', '华为昇腾 Ascend 910B 64GB', 'HUAWEI', 320.0, 64.0, 1200.0, 0.45, 0.35, 0.20, 0, 0.8592, 1, datetime('now'), datetime('now'), 0);

INSERT OR IGNORE INTO sys_setting (key, value, updated_at)
VALUES ('console.secret.key.version', '1', datetime('now'));

UPDATE sys_setting SET value = '15', updated_at = datetime('now')
WHERE key = 'schema.version';
