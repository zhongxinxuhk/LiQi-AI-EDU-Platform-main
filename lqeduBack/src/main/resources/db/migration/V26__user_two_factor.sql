-- P1-20 收口：学生端两步验证（TOTP）与备用码存储。
-- 策略与 V14 / V24 一致：只建表，不写入任何种子 / 演示数据；secret 与备用码
-- 哈希都由用户在真实启用流程中产生（见 cn.sec.hn.lqedu.iam.TwoFactorService）。

-- A. 用户两步验证状态：一行 = 一个用户的一次登记。
--    status: PENDING（已生成密钥、尚未用验证码确认）/ ENABLED（已启用、登录时强制校验）。
--    secret 为 Base32（RFC 4648，无填充）编码的 TOTP 密钥，仅存服务端；接口只在
--    PENDING 阶段回显一次，供用户录入认证器，之后不再返回。
--    failed_attempts / locked_until 为登录期校验的防爆破计数：连续失败 5 次锁 10 分钟。
CREATE TABLE IF NOT EXISTS sys_user_two_factor (
    user_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    secret VARCHAR(64) NOT NULL,
    status VARCHAR(16) NOT NULL DEFAULT 'PENDING',
    failed_attempts INTEGER NOT NULL DEFAULT 0,
    locked_until TIMESTAMPTZ,
    last_failed_at TIMESTAMPTZ,
    enabled_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_user_two_factor_status CHECK (status IN ('PENDING', 'ENABLED')),
    CONSTRAINT chk_user_two_factor_attempts CHECK (failed_attempts >= 0)
);

-- B. 备用码：一行 = 一个一次性备用码的 BCrypt 哈希，不存明文。
--    used_at 非空表示已消费；「取未用码」按 (user_id, used_at IS NULL) 过滤。
CREATE TABLE IF NOT EXISTS sys_user_two_factor_backup_code (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    code_hash VARCHAR(120) NOT NULL,
    used_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, code_hash)
);

-- 部分索引：仅覆盖未使用的备用码（登录校验与状态统计都走这条路径）。
CREATE INDEX IF NOT EXISTS idx_user_two_factor_backup_unused
    ON sys_user_two_factor_backup_code (user_id)
    WHERE used_at IS NULL;