-- 第 4 期子束 1：考试考核（学生端 `/student/exam` 的数据源）
-- 规则依据：《第 4 期业务规则确认单》已于 2026-10-06 按推荐确认 ——
--   A1 教师创建（created_by）；A2 挂课程（可见性经「课程 ↔ 班级」绑定判定）；
--   A3 题目随卷、6 题型；A4 客观题自动判 / 编程与主观题评分未接入（分数可空）；
--   A5 时间窗 + 总分快照、无重考（(exam_id, student_id) 唯一）。
-- 策略：只建表，不写入任何种子 / 演示数据 —— 空表在页面上呈现空态，绝不以假考试填充。

CREATE TABLE IF NOT EXISTS edu_exam (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    status VARCHAR(16) NOT NULL DEFAULT 'DRAFT',
    start_at TIMESTAMPTZ,
    end_at TIMESTAMPTZ,
    duration_minutes INTEGER NOT NULL,
    total_score NUMERIC(6, 2) NOT NULL DEFAULT 100,
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT edu_exam_status_check CHECK (status IN ('DRAFT', 'PUBLISHED', 'CLOSED')),
    CONSTRAINT edu_exam_duration_check CHECK (duration_minutes > 0),
    CONSTRAINT edu_exam_window_check CHECK (end_at IS NULL OR start_at IS NULL OR end_at >= start_at)
);

CREATE INDEX IF NOT EXISTS idx_edu_exam_course_status
    ON edu_exam (course_id, status, start_at);

CREATE TABLE IF NOT EXISTS edu_exam_question (
    id UUID PRIMARY KEY,
    exam_id UUID NOT NULL REFERENCES edu_exam(id) ON DELETE CASCADE,
    question_type VARCHAR(24) NOT NULL,
    stem TEXT NOT NULL,
    options JSONB,
    reference_answer JSONB,
    score NUMERIC(6, 2) NOT NULL,
    sort_order INTEGER NOT NULL DEFAULT 0,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT edu_exam_question_type_check CHECK (question_type IN
        ('SINGLE_CHOICE', 'MULTIPLE_CHOICE', 'TRUE_FALSE', 'FILL_BLANK', 'PROGRAMMING', 'SUBJECTIVE')),
    CONSTRAINT edu_exam_question_score_check CHECK (score > 0)
);

CREATE INDEX IF NOT EXISTS idx_edu_exam_question_exam
    ON edu_exam_question (exam_id, sort_order, created_at);

CREATE TABLE IF NOT EXISTS edu_exam_submission (
    id UUID PRIMARY KEY,
    exam_id UUID NOT NULL REFERENCES edu_exam(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    status VARCHAR(24) NOT NULL DEFAULT 'SUBMITTED',
    score NUMERIC(6, 2),
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    graded_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    graded_at TIMESTAMPTZ,
    CONSTRAINT edu_exam_submission_status_check CHECK (status IN
        ('SUBMITTED', 'AUTO_GRADED', 'PENDING_REVIEW', 'GRADED')),
    CONSTRAINT edu_exam_submission_unique UNIQUE (exam_id, student_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_exam_submission_student
    ON edu_exam_submission (student_id, submitted_at DESC);

CREATE TABLE IF NOT EXISTS edu_exam_answer (
    id UUID PRIMARY KEY,
    submission_id UUID NOT NULL REFERENCES edu_exam_submission(id) ON DELETE CASCADE,
    question_id UUID NOT NULL REFERENCES edu_exam_question(id) ON DELETE CASCADE,
    answer JSONB,
    is_correct BOOLEAN,
    score NUMERIC(6, 2),
    graded_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    graded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT edu_exam_answer_unique UNIQUE (submission_id, question_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_exam_answer_question
    ON edu_exam_answer (question_id);
