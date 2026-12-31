-- P8 异构算力与混合 GPU 弹性调度：时间窗预约与跨池借用租约 [TD-6.2 / ACR-32 / ACR-33]

CREATE TABLE sched.time_window_reservation (
  id                  UUID PRIMARY KEY,
  pool_id             VARCHAR(160) NOT NULL,
  course_code         VARCHAR(100),
  class_id            VARCHAR(100),
  image_id            VARCHAR(200) NOT NULL,
  reserved_gpu_kappa  DOUBLE PRECISION NOT NULL DEFAULT 0 CHECK (reserved_gpu_kappa >= 0),
  reserved_cpu_cores  INTEGER NOT NULL DEFAULT 4 CHECK (reserved_cpu_cores > 0),
  start_at            TIMESTAMP WITH TIME ZONE NOT NULL,
  end_at              TIMESTAMP WITH TIME ZONE NOT NULL,
  prewarm_status      VARCHAR(32) NOT NULL DEFAULT 'PENDING'
                      CHECK (prewarm_status IN ('PENDING','PREWARMING','READY','FAILED')),
  state               VARCHAR(32) NOT NULL DEFAULT 'SCHEDULED'
                      CHECK (state IN ('SCHEDULED','ACTIVE','COMPLETED','CANCELED')),
  created_by          VARCHAR(120) NOT NULL DEFAULT 'teacher',
  created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_sched_reservation_window ON sched.time_window_reservation(pool_id, state, start_at, end_at);

CREATE TABLE sched.pool_borrow_lease (
  id                  UUID PRIMARY KEY,
  from_pool_id        VARCHAR(160) NOT NULL,
  to_pool_id          VARCHAR(160) NOT NULL,
  job_id              UUID,
  borrowed_gpu_kappa  DOUBLE PRECISION NOT NULL DEFAULT 1.0 CHECK (borrowed_gpu_kappa >= 0),
  borrowed_cpu_cores  INTEGER NOT NULL DEFAULT 4 CHECK (borrowed_cpu_cores >= 0),
  artifact_s3_uri     TEXT,
  artifact_synced     BOOLEAN NOT NULL DEFAULT FALSE,
  state               VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                      CHECK (state IN ('ACTIVE','RETURNED','EXPIRED')),
  lease_until         TIMESTAMP WITH TIME ZONE NOT NULL,
  returned_at         TIMESTAMP WITH TIME ZONE,
  created_at          TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT CURRENT_TIMESTAMP
);

CREATE INDEX ix_sched_borrow_expiry ON sched.pool_borrow_lease(state, lease_until);
