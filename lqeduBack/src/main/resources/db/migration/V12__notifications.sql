-- P1-6 消息通知与站内信（RabbitMQ 异步通道预留，当前直写 DB）
CREATE TABLE IF NOT EXISTS edu_notification (
    id UUID PRIMARY KEY,
    recipient_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    sender_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    type VARCHAR(32) NOT NULL DEFAULT 'SYSTEM',
    title VARCHAR(200) NOT NULL,
    content TEXT,
    link TEXT,
    read_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_notification_recipient
    ON edu_notification (recipient_id, read_at, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_edu_notification_type
    ON edu_notification (type, created_at DESC);

CREATE TABLE IF NOT EXISTS edu_notification_template (
    id UUID PRIMARY KEY,
    code VARCHAR(100) UNIQUE,
    title_template VARCHAR(200) NOT NULL,
    content_template TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);