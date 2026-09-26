-- P1-3 作业 / 考试 / 项目提交
CREATE TABLE IF NOT EXISTS edu_assignment (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    chapter_id UUID REFERENCES edu_course_chapter(id) ON DELETE SET NULL,
    template_id UUID REFERENCES edu_experiment_template(id) ON DELETE SET NULL,
    title VARCHAR(200) NOT NULL,
    type VARCHAR(32) NOT NULL DEFAULT 'HOMEWORK',
    description TEXT,
    total_score NUMERIC(6, 2) NOT NULL DEFAULT 100,
    deadline TIMESTAMPTZ,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_assignment_course
    ON edu_assignment (course_id, status, deadline);

CREATE TABLE IF NOT EXISTS edu_submission (
    id UUID PRIMARY KEY,
    assignment_id UUID NOT NULL REFERENCES edu_assignment(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    content TEXT,
    file_url TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'SUBMITTED',
    submitted_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    graded_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    score NUMERIC(6, 2),
    feedback TEXT,
    graded_at TIMESTAMPTZ,
    UNIQUE (assignment_id, student_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_submission_assignment
    ON edu_submission (assignment_id, submitted_at DESC);

CREATE INDEX IF NOT EXISTS idx_edu_submission_student
    ON edu_submission (student_id, submitted_at DESC);