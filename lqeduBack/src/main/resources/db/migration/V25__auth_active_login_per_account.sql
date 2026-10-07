-- P1-12 复盘修正：单设备占位键由 (role, username) 收紧为 username。
-- 背景：role 来自登录信封、受客户端控制（BFF 只校验「与挑战一致」，而挑战 role 由调用方自选）——
--       自选 role 可为同一账号写第二条占用，绕过单设备策略（复盘发现；真实 UI 恒发 student，仅构造请求可触发）。
-- 影响面：sys_auth_active_login 为 V24 当日新表，无历史数据包袱；role 列保留为「最近一次登录声明角色」记录列。
-- 稳妥起见先按 username 去重（保留 (expires_at, role) 最大的一行），再换主键。

DELETE FROM sys_auth_active_login a
 USING sys_auth_active_login b
 WHERE a.username = b.username
   AND (a.expires_at, a.role) < (b.expires_at, b.role);

ALTER TABLE sys_auth_active_login DROP CONSTRAINT sys_auth_active_login_pkey;
ALTER TABLE sys_auth_active_login ADD CONSTRAINT sys_auth_active_login_pkey PRIMARY KEY (username);
