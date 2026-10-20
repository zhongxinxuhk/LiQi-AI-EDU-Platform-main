-- 草稿只保存学生答案；版本号阻止旧页面覆盖新答案。
ALTER TABLE edu_exam_attempt
    ADD COLUMN draft_answers JSONB NOT NULL DEFAULT '[]'::jsonb,
    ADD COLUMN draft_revision BIGINT NOT NULL DEFAULT 0 CHECK (draft_revision >= 0),
    ADD COLUMN draft_saved_at TIMESTAMPTZ,
    ADD COLUMN auto_submit_retry_at TIMESTAMPTZ,
    ADD COLUMN completed_at TIMESTAMPTZ,
    ADD COLUMN auto_submit_enabled BOOLEAN NOT NULL DEFAULT FALSE;

-- 升级前的尝试没有服务端答案，不能追溯补交空卷并产生零分。
-- 新开考默认启用；旧尝试只有在截止前成功保存一次答案后才启用新规则。
ALTER TABLE edu_exam_attempt ALTER COLUMN auto_submit_enabled SET DEFAULT TRUE;

UPDATE edu_exam_attempt a SET completed_at=s.submitted_at
    FROM edu_exam_submission s WHERE a.exam_id=s.exam_id AND a.student_id=s.student_id;
CREATE INDEX idx_exam_attempt_deadline ON edu_exam_attempt(deadline_at, exam_id, student_id)
    WHERE completed_at IS NULL AND auto_submit_enabled;

ALTER TABLE edu_exam_submission
    ADD COLUMN submission_source VARCHAR(16) NOT NULL DEFAULT 'MANUAL'
        CHECK (submission_source IN ('MANUAL', 'TIMEOUT'));
