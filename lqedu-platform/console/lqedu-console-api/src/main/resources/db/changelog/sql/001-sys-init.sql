-- =============================================================================
-- FORGE AI LAB 底座控制台（lqedu-console-api）完整 SQLite Schema 与预置种子数据
-- 对应 TD §5 / §6 / §7.4 / §10.2；全部语句幂等，兼容全新建库与存量库重放。
-- =============================================================================

-- 1. 系统配置、管理员账号与密钥台账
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

-- 2. 数据源、节点、服务绑定、复制与变更审批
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
  host             TEXT,
  port             INTEGER,
  database_name    TEXT,
  username         TEXT,
  password_cipher  TEXT,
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
  role             TEXT NOT NULL DEFAULT 'PRIMARY'
                   CHECK (role IN ('PRIMARY','STANDBY')),
  enabled          INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  sync_state       TEXT NOT NULL DEFAULT 'PENDING'
                   CHECK (sync_state IN ('PENDING','SYNCING','SYNCED','FAILED')),
  sync_note        TEXT,
  registered_at    TEXT,
  updated_at       TEXT,
  version          INTEGER NOT NULL DEFAULT 0,
  UNIQUE (service_code, datasource_id)
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_ds_binding_service_role
  ON sys_datasource_binding(service_code, role)
  WHERE enabled = 1;
CREATE INDEX IF NOT EXISTS ix_ds_binding_service
  ON sys_datasource_binding(service_code, enabled);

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
  id             TEXT PRIMARY KEY,
  datasource_id  TEXT NOT NULL REFERENCES sys_datasource(id),
  kind           TEXT NOT NULL
                 CHECK (kind IN ('SWITCH_ENGINE','ADD_STANDBY','PROMOTE','MIGRATE','PARAM')),
  from_snapshot  TEXT,
  to_snapshot    TEXT,
  plan_json      TEXT,
  state          TEXT NOT NULL DEFAULT 'PENDING'
                 CHECK (state IN ('PENDING','APPROVED','REJECTED','RUNNING','DONE','FAILED','ROLLED_BACK')),
  requested_by   TEXT NOT NULL,
  approved_by    TEXT,
  reason         TEXT NOT NULL,
  cooldown_until TEXT,
  created_at     TEXT NOT NULL,
  approved_at    TEXT,
  executed_at    TEXT,
  finished_at    TEXT
);

-- 3. 基础设施中间件 / 算力平台 / 对象存储接入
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
  version         INTEGER NOT NULL DEFAULT 0,
  secret_cipher   TEXT
);

-- 4. 后台任务引擎与操作审计日志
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
  updated_at       TEXT NOT NULL,
  title            TEXT
);

CREATE INDEX IF NOT EXISTS ix_task_dispatch ON sys_task(state, queue_code, priority, scheduled_at);
CREATE INDEX IF NOT EXISTS ix_task_lease ON sys_task(state, lease_until);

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

CREATE INDEX IF NOT EXISTS ix_task_event_at ON sys_task_event(at);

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

-- 5. 应用目录、服务注册、实例健康监控与拓扑依赖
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

CREATE TABLE IF NOT EXISTS sys_service (
  id              TEXT PRIMARY KEY,
  name            TEXT NOT NULL UNIQUE,
  endpoint        TEXT NOT NULL,
  protocol        TEXT NOT NULL DEFAULT 'HTTP'
                  CHECK (protocol IN ('HTTP','HTTPS','WS','WSS')),
  health_path     TEXT NOT NULL DEFAULT '/api/v1/ping',
  description     TEXT,
  enabled         INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state           TEXT NOT NULL DEFAULT 'UNKNOWN' CHECK (state IN ('UNKNOWN','UP','DOWN')),
  last_checked_at TEXT,
  last_note       TEXT,
  created_at      TEXT NOT NULL,
  updated_at      TEXT NOT NULL,
  version         INTEGER NOT NULL DEFAULT 0,
  code            TEXT,
  port            INTEGER,
  app_version     TEXT,
  app_id          TEXT,
  domain          TEXT,
  tier            TEXT,
  owner           TEXT,
  git_sha         TEXT,
  build_time      TEXT,
  api_prefix      TEXT,
  openapi_url     TEXT,
  health_url      TEXT,
  metrics_url     TEXT,
  event_topics    TEXT,
  manifest_json   TEXT,
  drift_state     TEXT NOT NULL DEFAULT 'UNKNOWN'
                  CHECK (drift_state IN ('UNKNOWN','IN_SYNC','DRIFT')),
  lifecycle       TEXT NOT NULL DEFAULT 'ACTIVE'
                  CHECK (lifecycle IN ('ACTIVE','BETA','DEPRECATED','RETIRED')),
  registered_at   TEXT,
  auth_type       TEXT NOT NULL DEFAULT 'NONE'
                  CHECK (auth_type IN ('NONE','BASIC','TOKEN')),
  auth_username   TEXT,
  auth_secret_cipher TEXT,
  auth_header     TEXT,
  address_source  TEXT NOT NULL DEFAULT 'AUTO'
                  CHECK (address_source IN ('AUTO','MANUAL')),
  internal_endpoint TEXT
);

CREATE UNIQUE INDEX IF NOT EXISTS ux_service_code
  ON sys_service(code) WHERE code IS NOT NULL;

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
  service_id     TEXT NOT NULL,
  instance_key   TEXT NOT NULL,
  minute         TEXT NOT NULL,
  probes         INTEGER NOT NULL DEFAULT 0,
  failures       INTEGER NOT NULL DEFAULT 0,
  p95_latency_ms INTEGER,
  latency_sum_ms INTEGER NOT NULL DEFAULT 0,
  latency_max_ms INTEGER,
  updated_at     TEXT NOT NULL,
  PRIMARY KEY (service_id, instance_key, minute)
);

CREATE INDEX IF NOT EXISTS ix_health_minute_minute
  ON sys_health_minute(minute);

CREATE TABLE IF NOT EXISTS sys_service_dependency (
  id                    TEXT PRIMARY KEY,
  service_id            TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  depends_on_service_id TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  kind                  TEXT NOT NULL DEFAULT 'HTTP',
  created_at            TEXT NOT NULL,
  UNIQUE (service_id, depends_on_service_id, kind)
);

CREATE INDEX IF NOT EXISTS ix_service_dependency_target
  ON sys_service_dependency(depends_on_service_id);

-- 6. 身份供应商目录、组织与组织身份源、通知渠道与邮件资源池
CREATE TABLE IF NOT EXISTS sys_iam_channel (
  id              TEXT PRIMARY KEY,
  name            TEXT NOT NULL UNIQUE,
  type            TEXT NOT NULL CHECK (type IN ('FEISHU','WECOM','LDAP','OIDC','SAML')),
  scene           TEXT NOT NULL DEFAULT 'LOGIN',
  endpoint        TEXT,
  client_id       TEXT,
  secret_cipher   TEXT,
  enabled         INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  state           TEXT NOT NULL DEFAULT 'UNKNOWN'
                  CHECK (state IN ('UNKNOWN','READY','DISABLED')),
  last_note       TEXT,
  last_checked_at TEXT,
  created_at      TEXT NOT NULL,
  updated_at      TEXT NOT NULL,
  version         INTEGER NOT NULL DEFAULT 0,
  organization    TEXT,
  sync_state      TEXT NOT NULL DEFAULT 'PENDING'
                  CHECK (sync_state IN ('PENDING','SYNCED','FAILED')),
  sync_note       TEXT,
  synced_at       TEXT
);

CREATE INDEX IF NOT EXISTS ix_iam_channel_type ON sys_iam_channel(type, enabled);

CREATE TABLE IF NOT EXISTS sys_notify_channel (
  id                   TEXT PRIMARY KEY,
  name                 TEXT NOT NULL UNIQUE,
  type                 TEXT NOT NULL CHECK (type IN ('FEISHU_WEBHOOK','EMAIL')),
  scene                TEXT NOT NULL DEFAULT 'GENERAL',
  enabled              INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  webhook_cipher       TEXT,
  smtp_host            TEXT,
  smtp_port            INTEGER,
  smtp_username        TEXT,
  smtp_password_cipher TEXT,
  from_address         TEXT,
  from_name            TEXT,
  ssl_enabled          INTEGER NOT NULL DEFAULT 1 CHECK (ssl_enabled IN (0,1)),
  starttls_enabled     INTEGER NOT NULL DEFAULT 0 CHECK (starttls_enabled IN (0,1)),
  daily_limit          INTEGER NOT NULL DEFAULT 400,
  sent_today           INTEGER NOT NULL DEFAULT 0,
  priority             INTEGER NOT NULL DEFAULT 100,
  state                TEXT NOT NULL DEFAULT 'READY'
                       CHECK (state IN ('UNKNOWN','READY','DISABLED')),
  last_note            TEXT,
  last_checked_at      TEXT,
  created_at           TEXT NOT NULL,
  updated_at           TEXT NOT NULL,
  version              INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS ix_notify_channel_type ON sys_notify_channel(type, enabled);

CREATE TABLE IF NOT EXISTS sys_notify_binding (
  id         TEXT PRIMARY KEY,
  channel_id TEXT NOT NULL REFERENCES sys_notify_channel(id) ON DELETE CASCADE,
  service_id TEXT NOT NULL REFERENCES sys_service(id) ON DELETE CASCADE,
  created_at TEXT NOT NULL,
  UNIQUE (channel_id, service_id)
);

CREATE INDEX IF NOT EXISTS ix_notify_binding_service ON sys_notify_binding(service_id);
CREATE INDEX IF NOT EXISTS ix_notify_binding_channel ON sys_notify_binding(channel_id);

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

CREATE INDEX IF NOT EXISTS ix_sys_org_idp_org_priority
  ON sys_org_idp(organization_id, priority, id);
CREATE UNIQUE INDEX IF NOT EXISTS uk_sys_org_idp_default
  ON sys_org_idp(organization_id)
  WHERE is_default = 1 AND enabled = 1;

CREATE TABLE IF NOT EXISTS sys_idp_channel (
  id                TEXT PRIMARY KEY,
  code              TEXT NOT NULL UNIQUE,
  name              TEXT NOT NULL,
  protocol          TEXT NOT NULL
                    CHECK (protocol IN ('FEISHU','OAUTH2','OIDC','CAS','SAML','LDAP')),
  authorization_url TEXT,
  token_url         TEXT,
  userinfo_url      TEXT,
  qr_login_url      TEXT,
  scopes            TEXT,
  icon              TEXT,
  description       TEXT,
  sort_order        INTEGER NOT NULL DEFAULT 100 CHECK (sort_order >= 0),
  enabled           INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  builtin           INTEGER NOT NULL DEFAULT 0 CHECK (builtin IN (0,1)),
  created_at        TEXT NOT NULL,
  updated_at        TEXT NOT NULL,
  version           INTEGER NOT NULL DEFAULT 0
);

CREATE INDEX IF NOT EXISTS ix_sys_idp_channel_sort
  ON sys_idp_channel(sort_order, code);

-- 7. 告警规则、告警事件与 SLO
CREATE TABLE IF NOT EXISTS sys_alert_rule (
  id             TEXT PRIMARY KEY,
  name           TEXT NOT NULL,
  service_code   TEXT,
  metric         TEXT NOT NULL
                 CHECK (metric IN ('INSTANCE_DOWN','SERVICE_DOWN','PROBE_FAILURE_RATE','P95_LATENCY')),
  comparator     TEXT NOT NULL DEFAULT '>='
                 CHECK (comparator IN ('>','>=')),
  threshold      REAL NOT NULL,
  window_minutes INTEGER NOT NULL DEFAULT 5
                 CHECK (window_minutes BETWEEN 1 AND 1440),
  severity       TEXT NOT NULL DEFAULT 'WARNING'
                 CHECK (severity IN ('INFO','WARNING','CRITICAL')),
  enabled        INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  silence_until  TEXT,
  description    TEXT,
  created_at     TEXT NOT NULL,
  updated_at     TEXT NOT NULL,
  version        INTEGER NOT NULL DEFAULT 0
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

CREATE UNIQUE INDEX IF NOT EXISTS ux_alert_event_active
  ON sys_alert_event(dedup_key) WHERE status <> 'RESOLVED';
CREATE INDEX IF NOT EXISTS ix_alert_event_status
  ON sys_alert_event(status, last_seen_at DESC);
CREATE INDEX IF NOT EXISTS ix_alert_event_service
  ON sys_alert_event(service_code, status);

CREATE TABLE IF NOT EXISTS sys_slo (
  id           TEXT PRIMARY KEY,
  service_code TEXT NOT NULL,
  name         TEXT NOT NULL,
  metric       TEXT NOT NULL CHECK (metric IN ('AVAILABILITY','P95_LATENCY')),
  target       REAL NOT NULL CHECK (target > 0 AND target < 1),
  threshold_ms INTEGER,
  window_days  INTEGER NOT NULL DEFAULT 30 CHECK (window_days BETWEEN 1 AND 365),
  enabled      INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  description  TEXT,
  created_at   TEXT NOT NULL,
  updated_at   TEXT NOT NULL,
  version      INTEGER NOT NULL DEFAULT 0,
  CHECK ((metric = 'P95_LATENCY' AND threshold_ms IS NOT NULL AND threshold_ms > 0)
      OR (metric = 'AVAILABILITY'))
);

CREATE INDEX IF NOT EXISTS ix_slo_service ON sys_slo(service_code);

-- 8. 底座高级能力：本地日志兜底、算力池、加速卡 κ 当量模型与在线备份台账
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
  id                 TEXT PRIMARY KEY,
  code               TEXT NOT NULL UNIQUE,
  name               TEXT NOT NULL UNIQUE,
  pool_type          TEXT NOT NULL DEFAULT 'TEACHING'
                     CHECK (pool_type IN ('TEACHING','RESEARCH','SHARED')),
  infra_id           TEXT REFERENCES sys_infra(id) ON DELETE SET NULL,
  reserved_ratio     REAL NOT NULL DEFAULT 0.30,
  borrow_threshold   REAL NOT NULL DEFAULT 0.80,
  max_borrow_minutes INTEGER NOT NULL DEFAULT 120,
  preempt_enabled    INTEGER NOT NULL DEFAULT 1 CHECK (preempt_enabled IN (0,1)),
  enabled            INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  description        TEXT,
  created_at         TEXT NOT NULL,
  updated_at         TEXT NOT NULL,
  version            INTEGER NOT NULL DEFAULT 0
);

CREATE TABLE IF NOT EXISTS sys_gpu_model (
  id             TEXT PRIMARY KEY,
  model_code     TEXT NOT NULL UNIQUE,
  name           TEXT NOT NULL,
  vendor         TEXT NOT NULL DEFAULT 'NVIDIA',
  fp16_tflops    REAL NOT NULL,
  vram_gb        REAL NOT NULL,
  bandwidth_gbps REAL NOT NULL,
  alpha          REAL NOT NULL DEFAULT 0.45,
  beta           REAL NOT NULL DEFAULT 0.35,
  gamma          REAL NOT NULL DEFAULT 0.20,
  is_baseline    INTEGER NOT NULL DEFAULT 0 CHECK (is_baseline IN (0,1)),
  kappa          REAL NOT NULL DEFAULT 1.0,
  enabled        INTEGER NOT NULL DEFAULT 1 CHECK (enabled IN (0,1)),
  created_at     TEXT NOT NULL,
  updated_at     TEXT NOT NULL,
  version        INTEGER NOT NULL DEFAULT 0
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

-- =============================================================================
-- 预置种子数据（全部幂等）
-- =============================================================================

INSERT OR IGNORE INTO sys_task_queue (code, concurrency, enabled, paused, updated_at)
VALUES
  ('default', 2, 1, 0, datetime('now')),
  ('migration', 1, 1, 0, datetime('now')),
  ('probe', 4, 1, 0, datetime('now'));

INSERT OR IGNORE INTO sys_business_app (id, code, name, owner, tier, created_at)
VALUES ('platform', 'platform', '平台底座', 'platform', 'PLATFORM', datetime('now'));

INSERT INTO sys_organization (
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

INSERT OR IGNORE INTO sys_idp_channel
  (id, code, name, protocol, authorization_url, token_url, userinfo_url,
   qr_login_url, scopes, icon, description, sort_order, enabled, builtin,
   created_at, updated_at, version)
VALUES
  ('builtin-feishu', 'FEISHU', '飞书', 'FEISHU',
   'https://accounts.feishu.cn/open-apis/authen/v1/authorize',
   'https://accounts.feishu.cn/oauth/v3/token',
   'https://open.feishu.cn/open-apis/authen/v1/user_info',
   'https://accounts.feishu.cn/accounts/page/login?app_id={clientId}',
   'contact:user.base:readonly',
   '飞书', '飞书开放平台网页应用登录；应用凭据由组织在 IAM 中维护。', 10, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-chaoxing', 'CHAOXING', '学习通', 'OAUTH2',
   'https://auth.chaoxing.com/connect/oauth2/authorize',
   'https://auth.chaoxing.com/sns/oauth2/access_token/v1.0',
   'https://v1.chaoxing.com/backSchool/user/getUserByTokenNew',
   'https://auth.chaoxing.com/connect/oauth2/authorize?appid={clientId}&redirect_uri={redirectUri}&response_type=code&scope=snsapi_base&state={state}',
   'snsapi_base',
   '学习通',
   '超星学习通开放平台 OAuth2 授权登录；组织机构通过机构账户在 IAM 中配置 APPID、APPKEY、单位 FID 及 AccessToken 等凭据开通。',
   15, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-github', 'GITHUB', 'GitHub', 'OAUTH2',
   'https://github.com/login/oauth/authorize',
   'https://github.com/login/oauth/access_token',
   'https://api.github.com/user',
   'https://github.com/login/device',
   'read:user user:email',
   'GitHub', 'GitHub OAuth App 登录；应用凭据由组织在 IAM 中维护。', 20, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-gitee', 'GITEE', 'Gitee', 'OAUTH2',
   'https://gitee.com/oauth/authorize',
   'https://gitee.com/oauth/token',
   'https://gitee.com/api/v5/user',
   'https://gitee.com/login',
   'user_info',
   'Gitee', 'Gitee OAuth 应用登录；应用凭据由组织在 IAM 中维护。', 30, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-douyin', 'DOUYIN', '抖音', 'OAUTH2',
   'https://open.douyin.com/platform/oauth/connect/',
   'https://open.douyin.com/oauth/access_token/',
   'https://open.douyin.com/oauth/userinfo/',
   'https://open.douyin.com/platform/oauth/connect/',
   'user_info',
   '抖音', '抖音开放平台网站应用授权登录；应用凭据由组织在 IAM 中维护。', 40, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-alipay', 'ALIPAY', '支付宝', 'OAUTH2',
   'https://openauth.alipay.com/oauth2/publicAppAuthorize.htm',
   'https://openapi.alipay.com/gateway.do',
   'https://openapi.alipay.com/gateway.do',
   'https://openauth.alipay.com/oauth2/publicAppAuthorize.htm',
   'auth_user',
   '支付宝', '支付宝开放平台网页/生活号授权登录；应用凭据由组织在 IAM 中维护。', 50, 1, 1,
   datetime('now'), datetime('now'), 0),
  ('builtin-modelscope', 'MODELSCOPE', '魔搭社区', 'OAUTH2',
   'https://modelscope.cn/oauth/authorize',
   'https://modelscope.cn/oauth/token',
   'https://modelscope.cn/api/v1/users/me',
   'https://modelscope.cn/login',
   'openid profile email',
   '魔搭', '魔搭社区 OAuth 登录；应用凭据由组织在 IAM 中维护。', 60, 1, 1,
   datetime('now'), datetime('now'), 0);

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
  ('seed-slo-console-api', 'console-api', '基座控制服务可用性', 'AVAILABILITY', 0.999, NULL, 30, 1,
   '主动探测成功率，30 天滚动窗口', datetime('now'), datetime('now'), 0),
  ('seed-slo-iam', 'iam', 'IAM 可用性', 'AVAILABILITY', 0.999, NULL, 30, 1,
   '主动探测成功率，30 天滚动窗口', datetime('now'), datetime('now'), 0);

INSERT OR IGNORE INTO sys_compute_pool(
    id, code, name, pool_type, reserved_ratio, borrow_threshold, max_borrow_minutes,
    preempt_enabled, enabled, description, created_at, updated_at, version)
VALUES
  ('pool-teaching', 'teaching-default', '教学实训默认算力池', 'TEACHING', 0.40, 0.85, 90, 1, 1, '优先保障课堂实验与作业评测', datetime('now'), datetime('now'), 0),
  ('pool-research', 'research-default', '科研训练弹性算力池', 'RESEARCH', 0.20, 0.75, 240, 1, 1, '支持跨池借用与检查点抢占', datetime('now'), datetime('now'), 0);

INSERT OR IGNORE INTO sys_gpu_model(
    id, model_code, name, vendor, fp16_tflops, vram_gb, bandwidth_gbps,
    alpha, beta, gamma, is_baseline, kappa, enabled, created_at, updated_at, version)
VALUES
  ('gpu-a100-80g', 'A100-80G', 'NVIDIA A100 80GB SXM', 'NVIDIA', 312.0, 80.0, 2039.0, 0.45, 0.35, 0.20, 1, 1.0, 1, datetime('now'), datetime('now'), 0),
  ('gpu-l40s', 'L40S-48G', 'NVIDIA L40S 48GB', 'NVIDIA', 362.0, 48.0, 864.0, 0.45, 0.35, 0.20, 0, 0.8168, 1, datetime('now'), datetime('now'), 0),
  ('gpu-4090', 'RTX-4090', 'NVIDIA RTX 4090 24GB', 'NVIDIA', 165.2, 24.0, 1008.0, 0.45, 0.35, 0.20, 0, 0.4421, 1, datetime('now'), datetime('now'), 0),
  ('gpu-910b', 'ASCEND-910B', '华为昇腾 Ascend 910B 64GB', 'HUAWEI', 320.0, 64.0, 1200.0, 0.45, 0.35, 0.20, 0, 0.8592, 1, datetime('now'), datetime('now'), 0);

-- 9. 基座 Docker 服务副本与自动故障顶替策略（持久化在基座 SQLite，不回写 .env）
CREATE TABLE IF NOT EXISTS sys_docker_policy (
  service_code     TEXT PRIMARY KEY,
  desired_replicas INTEGER NOT NULL DEFAULT 1 CHECK (desired_replicas BETWEEN 1 AND 16),
  auto_failover    INTEGER NOT NULL DEFAULT 1 CHECK (auto_failover IN (0,1)),
  lb_strategy      TEXT NOT NULL DEFAULT 'ROUND_ROBIN'
                   CHECK (lb_strategy IN ('ROUND_ROBIN','LEAST_CONN','IP_HASH')),
  updated_at       TEXT NOT NULL
);

INSERT OR IGNORE INTO sys_docker_policy(service_code, desired_replicas, auto_failover, lb_strategy, updated_at)
VALUES
  ('gateway',     2, 1, 'ROUND_ROBIN', datetime('now')),
  ('iam',         2, 1, 'ROUND_ROBIN', datetime('now')),
  ('academic',    2, 1, 'ROUND_ROBIN', datetime('now')),
  ('lab',         2, 1, 'ROUND_ROBIN', datetime('now')),
  ('audit',       2, 1, 'ROUND_ROBIN', datetime('now')),
  ('scheduler',   2, 1, 'ROUND_ROBIN', datetime('now')),
  ('provisioner', 1, 1, 'ROUND_ROBIN', datetime('now')),
  ('frontend',    2, 1, 'ROUND_ROBIN', datetime('now'));

INSERT OR IGNORE INTO sys_setting (key, value, updated_at)
VALUES ('console.secret.key.version', '1', datetime('now'));

INSERT INTO sys_setting (key, value, updated_at)
VALUES ('schema.version', '1', datetime('now'))
ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at;
