-- 固定服务目录：编码、端口、探测版本
ALTER TABLE sys_service ADD COLUMN code TEXT;
ALTER TABLE sys_service ADD COLUMN port INTEGER;
ALTER TABLE sys_service ADD COLUMN app_version TEXT;
CREATE UNIQUE INDEX IF NOT EXISTS ux_service_code
  ON sys_service(code) WHERE code IS NOT NULL;