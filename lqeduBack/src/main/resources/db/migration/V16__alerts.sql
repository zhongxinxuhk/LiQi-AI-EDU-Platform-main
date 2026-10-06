-- 第 5 期：告警中心（管理端 `/admin/monitoring/alerts` 的数据源）
-- 策略：只建表，不写入任何种子 / 演示数据 —— 告警由监控源在运行期写入
--       （数据源接入属第 7 期，见《硬编码数据全量替换方案》§5.1）；空表在页面上
--       呈现为空态，绝不以假告警填充（对应实施方案 §七.3「空数据有明确空态」）。
--
-- 设计要点：
--   1. severity / status 用 CHECK 约束钉死取值，避免写入方拼错后在页面上出现
--      无法归类的「幽灵告警」；Java 侧另有同名枚举互证。
--   2. handled_by 指向 app_user，处理人被删除时置空（SET NULL）而不是级联删除 ——
--      告警是审计性质的记录，不因人事变动而消失；处理人显示名由读取时 JOIN 取，
--      不冗余存储（改名后不会显示过期称呼，口径与审计日志一致）。
--   3. 索引按「管理端列表的排序与过滤」建：(status, created_at DESC) 服务状态过滤 +
--      倒序列表；(severity, created_at DESC) 服务级别过滤。
CREATE TABLE IF NOT EXISTS sys_alert (
    id UUID PRIMARY KEY,
    severity VARCHAR(16) NOT NULL,
    title VARCHAR(200) NOT NULL,
    source VARCHAR(100) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'ACTIVE',
    handled_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    handle_note TEXT,
    handled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT sys_alert_severity_check CHECK (severity IN ('CRITICAL', 'WARNING', 'INFO')),
    CONSTRAINT sys_alert_status_check CHECK (status IN ('ACTIVE', 'ACKNOWLEDGED', 'RESOLVED'))
);

CREATE INDEX IF NOT EXISTS idx_sys_alert_status_created
    ON sys_alert (status, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_sys_alert_severity_created
    ON sys_alert (severity, created_at DESC);
