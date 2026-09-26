-- P0-4 课程最小闭环：课程基础信息、课程教师关系、课程班级关系
CREATE TABLE IF NOT EXISTS edu_course (
    id UUID PRIMARY KEY,
    school_id UUID REFERENCES edu_school(id) ON DELETE SET NULL,
    code VARCHAR(100) UNIQUE,
    name VARCHAR(200) NOT NULL,
    description TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_course_status
    ON edu_course (status, updated_at DESC);

CREATE TABLE IF NOT EXISTS edu_course_teacher (
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    teacher_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role_label VARCHAR(80),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (course_id, teacher_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_course_teacher_teacher
    ON edu_course_teacher (teacher_id, course_id);

CREATE TABLE IF NOT EXISTS edu_course_class (
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    class_id UUID NOT NULL REFERENCES edu_class(id) ON DELETE CASCADE,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (course_id, class_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_course_class_class
    ON edu_course_class (class_id, course_id);