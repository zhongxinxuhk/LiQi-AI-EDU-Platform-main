-- P6 放置决策与节点资源视图 [TD-6.1 / TD-6.3]
-- 资源视图保留最近一次心跳；新鲜度由 last_heartbeat_at + TTL 判定，后续可加 Redis 缓存。

ALTER TABLE sched.job ADD COLUMN node_id VARCHAR(160);
ALTER TABLE sched.job ADD COLUMN pool_id VARCHAR(160);
CREATE INDEX ix_sched_job_node ON sched.job(node_id, status);

CREATE TABLE sched.resource_view (
  node_id           VARCHAR(160) PRIMARY KEY,
  pool_id           VARCHAR(160) NOT NULL,
  hostname          VARCHAR(255) NOT NULL,
  provider          VARCHAR(32) NOT NULL,
  status            VARCHAR(16) NOT NULL
                    CHECK (status IN ('READY','DRAINING','OFFLINE')),
  total_cpu_cores   INTEGER NOT NULL CHECK (total_cpu_cores > 0),
  used_cpu_cores    INTEGER NOT NULL CHECK (used_cpu_cores >= 0),
  total_memory_mb   INTEGER NOT NULL CHECK (total_memory_mb > 0),
  used_memory_mb    INTEGER NOT NULL CHECK (used_memory_mb >= 0),
  total_gpu_count   INTEGER NOT NULL DEFAULT 0 CHECK (total_gpu_count >= 0),
  used_gpu_count    INTEGER NOT NULL DEFAULT 0 CHECK (used_gpu_count >= 0),
  gpu_model         VARCHAR(160),
  image_ids         TEXT,
  last_heartbeat_at TIMESTAMP WITH TIME ZONE NOT NULL,
  updated_at        TIMESTAMP WITH TIME ZONE NOT NULL,
  version           BIGINT NOT NULL DEFAULT 0,
  CHECK (used_cpu_cores <= total_cpu_cores),
  CHECK (used_memory_mb <= total_memory_mb),
  CHECK (used_gpu_count <= total_gpu_count)
);

CREATE INDEX ix_sched_resource_view_pool
  ON sched.resource_view(pool_id, status, last_heartbeat_at);

CREATE TABLE sched.placement_decision (
  id              UUID PRIMARY KEY,
  job_id          UUID NOT NULL REFERENCES sched.job(id) ON DELETE CASCADE,
  node_id         VARCHAR(160) NOT NULL,
  pool_id         VARCHAR(160) NOT NULL,
  score           DOUBLE PRECISION NOT NULL,
  candidate_count INTEGER NOT NULL CHECK (candidate_count > 0),
  score_detail    TEXT NOT NULL,
  created_at      TIMESTAMP WITH TIME ZONE NOT NULL
);

CREATE INDEX ix_sched_placement_job
  ON sched.placement_decision(job_id, created_at DESC);
