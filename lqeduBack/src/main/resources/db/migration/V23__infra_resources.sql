-- 第 7 期子束 1：算力 / 存储（C 类，外部数据源未接入）
-- 规则依据：方案 §4.3 —— 建预留表结构，页面显示「未接入 K8s / MinIO」，接入后切换数据源。
-- 策略：只建表，不写入任何种子 / 演示数据 —— 空表在页面上呈现空态并标注「未接入」，绝不以假数据填充。

CREATE TABLE IF NOT EXISTS sys_compute_node (
    id UUID PRIMARY KEY,
    node_name VARCHAR(128) NOT NULL,
    display_name VARCHAR(200),
    status VARCHAR(16) NOT NULL DEFAULT 'ONLINE',
    gpu_count INTEGER NOT NULL DEFAULT 0,
    gpu_usage_percent INTEGER,
    mem_usage_percent INTEGER,
    running_tasks INTEGER NOT NULL DEFAULT 0,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT sys_compute_node_name_unique UNIQUE (node_name),
    CONSTRAINT sys_compute_node_status_check CHECK (status IN ('ONLINE', 'OFFLINE')),
    CONSTRAINT sys_compute_node_gpu_count_check CHECK (gpu_count >= 0),
    CONSTRAINT sys_compute_node_gpu_usage_check CHECK (gpu_usage_percent IS NULL OR gpu_usage_percent BETWEEN 0 AND 100),
    CONSTRAINT sys_compute_node_mem_usage_check CHECK (mem_usage_percent IS NULL OR mem_usage_percent BETWEEN 0 AND 100),
    CONSTRAINT sys_compute_node_running_tasks_check CHECK (running_tasks >= 0)
);

-- 用户配额（预留）：limit / used 分离；接入后由配额服务写入，撤回 / 发放界面另行立项
CREATE TABLE IF NOT EXISTS sys_quota (
    id UUID PRIMARY KEY,
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    quota_type VARCHAR(16) NOT NULL,
    limit_amount NUMERIC(18, 4) NOT NULL,
    used_amount NUMERIC(18, 4) NOT NULL DEFAULT 0,
    unit VARCHAR(16) NOT NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT sys_quota_type_check CHECK (quota_type IN ('COMPUTE', 'STORAGE')),
    CONSTRAINT sys_quota_limit_check CHECK (limit_amount >= 0),
    CONSTRAINT sys_quota_used_check CHECK (used_amount >= 0),
    CONSTRAINT sys_quota_user_type_unique UNIQUE (user_id, quota_type)
);

-- 存储桶（预留，按 bucket 维度）：字节数允许未知（NULL）—— 未知 != 0，页面显示「—」
CREATE TABLE IF NOT EXISTS sys_storage_bucket (
    id UUID PRIMARY KEY,
    bucket_name VARCHAR(128) NOT NULL,
    display_name VARCHAR(200),
    total_bytes BIGINT,
    used_bytes BIGINT,
    object_count BIGINT,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT sys_storage_bucket_name_unique UNIQUE (bucket_name),
    CONSTRAINT sys_storage_bucket_total_check CHECK (total_bytes IS NULL OR total_bytes >= 0),
    CONSTRAINT sys_storage_bucket_used_check CHECK (used_bytes IS NULL OR used_bytes >= 0),
    CONSTRAINT sys_storage_bucket_objects_check CHECK (object_count IS NULL OR object_count >= 0)
);