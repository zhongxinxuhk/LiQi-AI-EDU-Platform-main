-- 飞书多组织应用：一个组织可登记多个 FEISHU 渠道，并记录向 IAM 的同步状态
ALTER TABLE sys_iam_channel ADD COLUMN organization TEXT;
ALTER TABLE sys_iam_channel ADD COLUMN sync_state TEXT NOT NULL DEFAULT 'PENDING'
  CHECK (sync_state IN ('PENDING','SYNCED','FAILED'));
ALTER TABLE sys_iam_channel ADD COLUMN sync_note TEXT;
ALTER TABLE sys_iam_channel ADD COLUMN synced_at TEXT;

UPDATE sys_iam_channel
   SET organization = name
 WHERE organization IS NULL;

UPDATE sys_setting SET value = '6', updated_at = datetime('now')
WHERE key = 'schema.version';
