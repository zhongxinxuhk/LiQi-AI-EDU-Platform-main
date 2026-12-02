-- 服务项数据源分配：一个服务最多一个主库、一个备库。
-- 注册信息（绑定、角色、建表同步状态）以底座控制台为准，IAM 只接收运行期快照。

ALTER TABLE sys_datasource_binding ADD COLUMN role TEXT NOT NULL DEFAULT 'PRIMARY'
  CHECK (role IN ('PRIMARY','STANDBY'));
ALTER TABLE sys_datasource_binding ADD COLUMN enabled INTEGER NOT NULL DEFAULT 1
  CHECK (enabled IN (0,1));
ALTER TABLE sys_datasource_binding ADD COLUMN sync_state TEXT NOT NULL DEFAULT 'PENDING'
  CHECK (sync_state IN ('PENDING','SYNCING','SYNCED','FAILED'));
ALTER TABLE sys_datasource_binding ADD COLUMN sync_note TEXT;
ALTER TABLE sys_datasource_binding ADD COLUMN registered_at TEXT;
ALTER TABLE sys_datasource_binding ADD COLUMN updated_at TEXT;
ALTER TABLE sys_datasource_binding ADD COLUMN version INTEGER NOT NULL DEFAULT 0;

UPDATE sys_datasource_binding SET updated_at = COALESCE(updated_at, created_at);

CREATE UNIQUE INDEX IF NOT EXISTS ux_ds_binding_service_role
  ON sys_datasource_binding(service_code, role)
  WHERE enabled = 1;
CREATE INDEX IF NOT EXISTS ix_ds_binding_service
  ON sys_datasource_binding(service_code, enabled);

UPDATE sys_setting SET value = '10', updated_at = datetime('now')
WHERE key = 'schema.version';