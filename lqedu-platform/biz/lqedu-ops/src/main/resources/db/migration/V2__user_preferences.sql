-- ============================================================================
-- FORGE AI LAB 砺器 · 用户偏好设置表（跨端持久化，替代浏览器 localStorage）
-- ============================================================================

CREATE TABLE IF NOT EXISTS ops.ops_user_preference (
    user_id     VARCHAR(128)             NOT NULL,
    pref_key    VARCHAR(128)             NOT NULL,
    pref_value  TEXT                     NOT NULL,
    updated_at  TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, pref_key)
);

CREATE INDEX IF NOT EXISTS idx_ops_user_pref_user ON ops.ops_user_preference (user_id);
