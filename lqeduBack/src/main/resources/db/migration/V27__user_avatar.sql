-- P2 收口：用户头像字节存储。
--
-- 背景：此前头像由前端 BFF 写入 public/uploads/avatars/ —— Serverless / 容器重建即丢、
-- 多实例不共享，且类型校验只看客户端声明的 MIME（可伪造）。改为落 PostgreSQL：
-- 存储策略与 V14 / V24 / V26 一致，只建表，不写入任何种子 / 演示数据；
-- 字节由用户在上传流程中产生（见 cn.sec.hn.lqedu.iam.UserAvatarService）。
--
-- 口径：
--   一行 = 一个用户「当前」头像，后传整体覆盖（ON CONFLICT DO UPDATE），不做历史版本；
--   content_type 存服务端魔数嗅探结果（不信任客户端声明），白名单与前端提示同口径；
--   byte_size 冗余存储，便于不取 BYTEA 时做元数据校验 / 展示；
--   尺寸与类型约束在 DB 层作为兜底，主校验在服务层（错误提示更友好）。
CREATE TABLE IF NOT EXISTS sys_user_avatar (
    user_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    content_type VARCHAR(64) NOT NULL,
    byte_size INTEGER NOT NULL,
    content BYTEA NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_user_avatar_content_type
        CHECK (content_type IN ('image/jpeg', 'image/png', 'image/webp', 'image/gif')),
    CONSTRAINT chk_user_avatar_byte_size
        CHECK (byte_size > 0 AND byte_size <= 2097152)
);