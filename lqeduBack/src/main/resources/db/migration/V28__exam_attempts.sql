-- 考试写流程：服务端记录首次开考和个人截止时间；不修改 V20，不灌业务数据。
CREATE TABLE edu_exam_attempt (
    exam_id UUID NOT NULL REFERENCES edu_exam(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    started_at TIMESTAMPTZ NOT NULL,
    deadline_at TIMESTAMPTZ NOT NULL,
    PRIMARY KEY (exam_id, student_id),
    CONSTRAINT edu_exam_attempt_deadline CHECK (deadline_at >= started_at)
);
