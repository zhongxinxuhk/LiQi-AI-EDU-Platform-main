-- P1-12：登录挑战（SM2/SM4 握手）与单设备登录状态从「进程内 Map」迁移到共享存储。
-- 背景：两处状态原为 Next BFF 的模块级 Map —— 多实例部署时 A 实例签发的挑战在 B 实例验不了、
--       单设备冲突检测互相看不见；进程重启即全部失效；过期挑战只增不删（挑战无过期清理）。
-- 策略：只建表，不写入任何种子 / 演示数据；行由登录链路在运行期写入，过期行由写入路径机会式清除。
-- 选型说明（为什么用 PG 而不是 Redis）：本仓 Redis 目前只承载健康探测，且本地 / CI 无 Redis 实例 ——
--       若把登录链路改为强依赖 Redis，则「没跑 docker compose 的环境登录整体失效」；
--       PG 是既有共享存储，集成测试可用嵌入式 PG 免 Docker 实证（与各期 *DbIT 同构）。
--
-- 表 1：sys_auth_challenge —— 一次性登录挑战（消费即删；过期行由创建路径机会式清理）
CREATE TABLE IF NOT EXISTS sys_auth_challenge (
    challenge_id VARCHAR(64) PRIMARY KEY,
    nonce VARCHAR(64) NOT NULL,
    role VARCHAR(16) NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_auth_challenge_id_not_blank CHECK (challenge_id <> ''),
    CONSTRAINT chk_auth_challenge_nonce_not_blank CHECK (nonce <> ''),
    CONSTRAINT chk_auth_challenge_role CHECK (role IN ('student', 'teacher', 'admin'))
);

-- 清理 / 过期判定的检索键（消费走主键点查，此索引服务于机会式清理）
CREATE INDEX IF NOT EXISTS idx_auth_challenge_expires_at ON sys_auth_challenge (expires_at);

-- 表 2：sys_auth_active_login —— 单设备登录占用（每 role + 用户名 一行）
-- username 存归一化（trim + 小写）形式，与旧实现 keyOf() 的大小写不敏感语义一致。
-- expires_at = 最近一次登录 + 7 天，与前端会话有效期（SESSION_EXPIRY_MS）对齐：
-- 过期行视为不存在 —— 修复旧实现「内存记录永不释放、旧会话早过期仍永久禁止新登录」的问题。
CREATE TABLE IF NOT EXISTS sys_auth_active_login (
    role VARCHAR(16) NOT NULL,
    username VARCHAR(128) NOT NULL,
    device_id VARCHAR(64) NOT NULL,
    device_label VARCHAR(128) NOT NULL,
    last_seen_at TIMESTAMPTZ NOT NULL,
    expires_at TIMESTAMPTZ NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (role, username),
    CONSTRAINT chk_auth_active_login_role CHECK (role IN ('student', 'teacher', 'admin')),
    CONSTRAINT chk_auth_active_login_username_not_blank CHECK (username <> ''),
    CONSTRAINT chk_auth_active_login_device_id_not_blank CHECK (device_id <> ''),
    CONSTRAINT chk_auth_active_login_device_label_not_blank CHECK (device_label <> '')
);

-- 机会式清理的检索键
CREATE INDEX IF NOT EXISTS idx_auth_active_login_expires_at ON sys_auth_active_login (expires_at);