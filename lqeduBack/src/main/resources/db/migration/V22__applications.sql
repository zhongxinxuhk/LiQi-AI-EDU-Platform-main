-- 第 4 期子束 3：我的申请（学生端 `/student/applications` 与工作台「我的申请」块的数据源）
-- 规则依据：《第 4 期业务规则确认单》已于 2026-10-06 按推荐确认 ——
--   C1 申请类型钉为 6 类枚举（算力资源 / 环境管理 / 竞赛管理 / AI 工具 / 资源管理 / 安全管理），
--      业务变更时另开迁移追加；
--   C2 单级审批（一名审批人一次结论）；review 表按 stage 设计，将来升多级 / 会签只加行、不改表；
--   C3 审批人为管理员（审批接口后续挂 /api/admin/applications，本期不建）；
--   C4 不做撤回 / 附件（原版无此类控件；附件依赖 MinIO，属第 7 期外部依赖）。
-- 可见性：申请是「学生本人」数据 —— 学生列表恒按 student_id 过滤，不存在全局视图。
-- 策略：只建表，不写入任何种子 / 演示数据 —— 空表在页面上呈现空态，绝不以假申请填充。

CREATE TABLE IF NOT EXISTS edu_application (
    id UUID PRIMARY KEY,
    student_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    category VARCHAR(32) NOT NULL,
    detail TEXT,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 撤回（withdrawn）按确认单 C4 不做；如未来要做，另开迁移扩展 CHECK
    CONSTRAINT edu_application_category_check CHECK (category IN
        ('COMPUTE_RESOURCE', 'ENVIRONMENT', 'COMPETITION', 'AI_TOOL', 'RESOURCE', 'SECURITY')),
    CONSTRAINT edu_application_status_check CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED'))
);

CREATE INDEX IF NOT EXISTS idx_edu_application_student
    ON edu_application (student_id, status, created_at DESC);

CREATE TABLE IF NOT EXISTS edu_application_review (
    id UUID PRIMARY KEY,
    application_id UUID NOT NULL REFERENCES edu_application(id) ON DELETE CASCADE,
    -- 单级审批固定 stage = 1；升多级 / 会签时同表追加 stage 2..N 行，不改表
    stage INTEGER NOT NULL DEFAULT 1,
    reviewer_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    decision VARCHAR(16) NOT NULL,
    comment TEXT,
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT edu_application_review_stage_check CHECK (stage >= 1),
    CONSTRAINT edu_application_review_decision_check CHECK (decision IN ('APPROVED', 'REJECTED')),
    CONSTRAINT edu_application_review_unique UNIQUE (application_id, stage)
);

CREATE INDEX IF NOT EXISTS idx_edu_application_review_application
    ON edu_application_review (application_id, stage);
