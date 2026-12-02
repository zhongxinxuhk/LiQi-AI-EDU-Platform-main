-- 飞书多组织应用：控制台推送的启用应用在此注册，IAM 运行期按 app_id 选择
CREATE TABLE IF NOT EXISTS iam_feishu_app (
    id UUID PRIMARY KEY,
    channel_id VARCHAR(160) UNIQUE,
    organization VARCHAR(160) NOT NULL,
    app_id VARCHAR(160) NOT NULL UNIQUE,
    app_secret TEXT NOT NULL,
    scopes TEXT,
    redirect_uri TEXT,
    enabled BOOLEAN NOT NULL DEFAULT TRUE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS ix_iam_feishu_app_enabled ON iam_feishu_app(enabled);

-- 只要控制台成功推送过一次（包括空列表），就以该表为准，不再回退旧单应用配置
CREATE TABLE IF NOT EXISTS iam_feishu_app_sync (
    id SMALLINT PRIMARY KEY CHECK (id = 1),
    synced_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);
