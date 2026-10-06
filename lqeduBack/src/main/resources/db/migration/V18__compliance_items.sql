-- 第 5 期：等保合规（管理端 `/admin/security/compliance` 的数据源）
-- 策略：只建表，不写入任何种子 / 演示数据 —— 检查项内容与评估结论属业务事实，
--       清单初始化需业务/安全负责人确认后由「配置化」写入能力录入（见《硬编码数据
--       全量替换方案》§5.1.4）；空表在页面上呈现为空态，绝不以「已通过 / 整改中」
--       等虚构结论填充（对应 §七.3 与 P0-4「假安全数据风险极高」）。
--
-- 设计要点：
--   1. category 用 CHECK 钉死 6 类（与页面分类徽标词表同源）：写入方拼错时显式报错，
--      而不是在页面上出现无法归类的「幽灵检查项」。
--   2. status 只开 PASSED / PARTIAL / IN_PROGRESS 三态（页面统计卡与状态徽标同源）；
--      「未评估」不落库 —— 未录入即没有该项，空态由页面承担；将来需要更多状态时
--      走新迁移并在页面同步词表。
--   3. sort_order 供检查项按人工顺序稳定展示（默认 0，created_at 兜底），
--      为后续配置化界面的排序预留。
CREATE TABLE IF NOT EXISTS sys_compliance_item (
    id UUID PRIMARY KEY,
    category VARCHAR(32) NOT NULL,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    status VARCHAR(16) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT sys_compliance_item_category_check CHECK (category IN
        ('IDENTITY', 'DATA_SECURITY', 'NETWORK_SECURITY', 'LOG_AUDIT', 'CONTAINER_SECURITY', 'COMPLIANCE')),
    CONSTRAINT sys_compliance_item_status_check CHECK (status IN ('PASSED', 'PARTIAL', 'IN_PROGRESS'))
);

CREATE INDEX IF NOT EXISTS idx_sys_compliance_item_order
    ON sys_compliance_item (sort_order, created_at);
