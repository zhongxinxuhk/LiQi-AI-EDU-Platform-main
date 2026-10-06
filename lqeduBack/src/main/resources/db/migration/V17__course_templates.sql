-- 第 5 期：课程模板（管理端 `/admin/courses/templates` 的数据源）
-- 策略：只建表，不写入任何种子 / 演示数据（对应实施方案 §七.3「空数据有明确空态」）。
--
-- 设计要点：
--   1. chapters 用 JSONB 存章节蓝图（数组，元素形如
--      {"name": "第 1 章 …", "experiments": 3}），供后续「从模板实例化课程」按需展开；
--      CHECK 钉死必须是数组 —— 读取侧用 jsonb_array_length / jsonb_array_elements 计算
--      章节数与实验数，非数组会在查询期直接报错（宁可显式失败，不要页面上出现错数）。
--   2. usage_count 记录「从模板实例化课程」的累计次数，默认 0；实例化入口尚未开放，
--      页面按真实值展示（0 次），不以演示数字填充。
--   3. status 只开 DRAFT / ACTIVE 两态（页面徽标仅这两态）；将来需要归档再走新迁移。
CREATE TABLE IF NOT EXISTS edu_course_template (
    id UUID PRIMARY KEY,
    name VARCHAR(200) NOT NULL,
    description TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    chapters JSONB NOT NULL DEFAULT '[]'::jsonb,
    usage_count INTEGER NOT NULL DEFAULT 0,
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT edu_course_template_status_check CHECK (status IN ('DRAFT', 'ACTIVE')),
    CONSTRAINT edu_course_template_chapters_check CHECK (jsonb_typeof(chapters) = 'array'),
    CONSTRAINT edu_course_template_usage_check CHECK (usage_count >= 0)
);

CREATE INDEX IF NOT EXISTS idx_edu_course_template_status_updated
    ON edu_course_template (status, updated_at DESC);
