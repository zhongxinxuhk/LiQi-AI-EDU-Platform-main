-- FORGE AI LAB 砺器 · 平台业务运营中后台（ops schema）初始化脚本
-- 服务独占 ops schema，面向运营团队（机构租户、公告通知、内容审核、工单客服），与技术运维基座完全解耦。

CREATE TABLE IF NOT EXISTS ops.ops_tenant_profile (
  id                UUID PRIMARY KEY,
  org_code          VARCHAR(80)  NOT NULL UNIQUE,
  org_name          VARCHAR(160) NOT NULL,
  plan_tier         VARCHAR(32)  NOT NULL DEFAULT 'STANDARD',
  max_students      INTEGER      NOT NULL DEFAULT 500,
  max_teachers      INTEGER      NOT NULL DEFAULT 50,
  monthly_gpu_hours INTEGER      NOT NULL DEFAULT 200,
  storage_quota_gb  INTEGER      NOT NULL DEFAULT 100,
  status            VARCHAR(32)  NOT NULL DEFAULT 'ACTIVE',
  contact_name      VARCHAR(120),
  contact_email     VARCHAR(160),
  remark            TEXT,
  expires_at        TIMESTAMP WITH TIME ZONE,
  created_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at        TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE TABLE IF NOT EXISTS ops.ops_announcement (
  id           UUID PRIMARY KEY,
  title        VARCHAR(200) NOT NULL,
  content      TEXT         NOT NULL,
  category     VARCHAR(32)  NOT NULL DEFAULT 'SYSTEM',
  priority     VARCHAR(32)  NOT NULL DEFAULT 'NORMAL',
  target_scope VARCHAR(32)  NOT NULL DEFAULT 'ALL',
  target_value VARCHAR(120),
  status       VARCHAR(32)  NOT NULL DEFAULT 'DRAFT',
  pinned       BOOLEAN      NOT NULL DEFAULT FALSE,
  publish_at   TIMESTAMP WITH TIME ZONE,
  expire_at    TIMESTAMP WITH TIME ZONE,
  created_by   VARCHAR(120) NOT NULL DEFAULT 'platform-ops',
  created_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at   TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_ops_announcement_status
  ON ops.ops_announcement(status, pinned, publish_at DESC);

CREATE TABLE IF NOT EXISTS ops.ops_announcement_read (
  announcement_id UUID        NOT NULL REFERENCES ops.ops_announcement(id) ON DELETE CASCADE,
  user_id         VARCHAR(80) NOT NULL,
  read_at         TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  PRIMARY KEY (announcement_id, user_id)
);

CREATE TABLE IF NOT EXISTS ops.ops_ticket (
  id               UUID PRIMARY KEY,
  ticket_no        VARCHAR(40)  NOT NULL UNIQUE,
  category         VARCHAR(32)  NOT NULL DEFAULT 'LAB_ENV',
  priority         VARCHAR(32)  NOT NULL DEFAULT 'MEDIUM',
  status           VARCHAR(32)  NOT NULL DEFAULT 'OPEN',
  title            VARCHAR(200) NOT NULL,
  description      TEXT         NOT NULL,
  reporter_user_id VARCHAR(80),
  reporter_name    VARCHAR(120),
  org_code         VARCHAR(80),
  assignee_name    VARCHAR(120),
  resolution_note  TEXT,
  created_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at       TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_ops_ticket_status
  ON ops.ops_ticket(status, priority, created_at DESC);

CREATE TABLE IF NOT EXISTS ops.ops_ticket_reply (
  id            UUID PRIMARY KEY,
  ticket_id     UUID         NOT NULL REFERENCES ops.ops_ticket(id) ON DELETE CASCADE,
  author_name   VARCHAR(120) NOT NULL,
  author_role   VARCHAR(32)  NOT NULL DEFAULT 'OPS',
  content       TEXT         NOT NULL,
  created_at    TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_ops_ticket_reply_ticket
  ON ops.ops_ticket_reply(ticket_id, created_at ASC);

CREATE TABLE IF NOT EXISTS ops.ops_content_review (
  id              UUID PRIMARY KEY,
  content_type    VARCHAR(32)  NOT NULL DEFAULT 'LAB_TEMPLATE',
  content_id      VARCHAR(120) NOT NULL,
  content_title   VARCHAR(200) NOT NULL,
  org_code        VARCHAR(80),
  submitter_name  VARCHAR(120) NOT NULL DEFAULT 'teacher',
  status          VARCHAR(32)  NOT NULL DEFAULT 'PENDING',
  featured        BOOLEAN      NOT NULL DEFAULT FALSE,
  tags            VARCHAR(240),
  reviewer_name   VARCHAR(120),
  review_comment  TEXT,
  reviewed_at     TIMESTAMP WITH TIME ZONE,
  created_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP,
  updated_at      TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX IF NOT EXISTS ix_ops_review_status
  ON ops.ops_content_review(status, featured, created_at DESC);

-- 预置初始示范数据（幂等）
INSERT INTO ops.ops_tenant_profile (
  id, org_code, org_name, plan_tier, max_students, max_teachers, monthly_gpu_hours, storage_quota_gb,
  status, contact_name, contact_email, remark
)
SELECT
  '11111111-1111-4111-8111-111111111101', 'default', 'FORGE AI LAB 默认示范院校', 'CAMPUS',
  2000, 120, 1000, 500, 'ACTIVE', '平台运营组', 'ops@agisec.ac.cn', '平台默认开通机构租户'
WHERE NOT EXISTS (SELECT 1 FROM ops.ops_tenant_profile WHERE org_code = 'default');

INSERT INTO ops.ops_announcement (
  id, title, content, category, priority, target_scope, status, pinned, publish_at, created_by
)
SELECT
  '22222222-2222-4222-8222-222222222201',
  '欢迎使用 FORGE AI LAB 砺器 · 人工智能实验室',
  '平台已完成容器化弹性算力与实验评测环境升级，支持 Python / PyTorch / 大模型微调实训；如遇账号或实验环境问题可通过工单中心反馈。',
  'SYSTEM', 'IMPORTANT', 'ALL', 'PUBLISHED', TRUE, CURRENT_TIMESTAMP, 'platform-ops'
WHERE NOT EXISTS (SELECT 1 FROM ops.ops_announcement WHERE id = '22222222-2222-4222-8222-222222222201');
