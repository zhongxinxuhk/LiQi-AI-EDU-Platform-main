-- 第 5 期第 4 子束：平台设置（管理端 `/admin/settings` 基础 / 通知 / 安全 / 外观四组的数据源）
-- 策略：只建表，不写入任何种子 / 演示数据 —— 平台名称、地址等属部署事实，
--       通知 / 安全 / 外观属管理员配置意图；表为空时页面呈现「未配置」，
--       绝不回退到演示值（见《硬编码数据全量替换方案》§5.1.4 与 P1-15）。
--
-- 设计要点：
--   1. setting_key 由后端 PlatformSettingKey 白名单强约束（未知键 400），
--      PRIMARY KEY 供 ON CONFLICT 幂等 upsert 使用；空键由 CHECK 拒绝。
--   2. value 统一 JSONB 标量（字符串 / 布尔 / 数字）—— CHECK 禁止数组与对象，
--      避免整块嵌套结构绕过按「键」的类型校验。
--   3. 「未配置」= 没有行：读取时回落未配置口径（文本空串 / 开关 false /
--      数值与枚举 null），清除某项即 DELETE 该行，不存空值行。
CREATE TABLE IF NOT EXISTS sys_platform_setting (
    setting_key VARCHAR(64) PRIMARY KEY,
    value JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_platform_setting_key_not_blank CHECK (setting_key <> ''),
    CONSTRAINT chk_platform_setting_value_scalar CHECK (jsonb_typeof(value) IN ('string', 'number', 'boolean'))
);
