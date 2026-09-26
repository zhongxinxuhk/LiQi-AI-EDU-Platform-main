-- P1-4 自动评测与人工评分
-- 自动评测当前为 Mock 模式：预留 Kubernetes 评分 Pod 接入点，真实环境就绪后
-- 由评分引擎替换 mock_score 计算并异步回填结果。
CREATE TABLE IF NOT EXISTS edu_grading_record (
    id UUID PRIMARY KEY,
    submission_id UUID NOT NULL REFERENCES edu_submission(id) ON DELETE CASCADE,
    mode VARCHAR(16) NOT NULL DEFAULT 'MANUAL',
    score NUMERIC(6, 2) NOT NULL,
    detail TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'SUCCEEDED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    finished_at TIMESTAMPTZ,
    UNIQUE (submission_id, mode)
);

CREATE INDEX IF NOT EXISTS idx_edu_grading_record_submission
    ON edu_grading_record (submission_id, created_at DESC);