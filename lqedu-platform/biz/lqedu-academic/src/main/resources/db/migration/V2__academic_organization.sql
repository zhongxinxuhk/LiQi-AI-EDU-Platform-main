CREATE TABLE IF NOT EXISTS edu_school (
    id UUID PRIMARY KEY,
    code VARCHAR(80) UNIQUE,
    name VARCHAR(160) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS edu_department (
    id UUID PRIMARY KEY,
    school_id UUID REFERENCES edu_school(id) ON DELETE SET NULL,
    code VARCHAR(80),
    name VARCHAR(160) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (school_id, code)
);

CREATE TABLE IF NOT EXISTS edu_major (
    id UUID PRIMARY KEY,
    department_id UUID REFERENCES edu_department(id) ON DELETE SET NULL,
    code VARCHAR(80),
    name VARCHAR(160) NOT NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    UNIQUE (department_id, code)
);

CREATE TABLE IF NOT EXISTS edu_class (
    id UUID PRIMARY KEY,
    school_id UUID REFERENCES edu_school(id) ON DELETE SET NULL,
    department_id UUID REFERENCES edu_department(id) ON DELETE SET NULL,
    major_id UUID REFERENCES edu_major(id) ON DELETE SET NULL,
    code VARCHAR(100) UNIQUE,
    name VARCHAR(160) NOT NULL,
    class_type VARCHAR(32) NOT NULL DEFAULT 'TEACHING',
    grade_year INTEGER,
    join_code VARCHAR(100) UNIQUE,
    join_enabled BOOLEAN NOT NULL DEFAULT TRUE,
    join_mode VARCHAR(32) NOT NULL DEFAULT 'TEACHER_APPROVAL',
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_class_org
    ON edu_class (school_id, department_id, major_id);

CREATE INDEX IF NOT EXISTS idx_edu_class_status
    ON edu_class (status, updated_at DESC);

CREATE TABLE IF NOT EXISTS edu_user_org (
    user_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
    school_id UUID REFERENCES edu_school(id) ON DELETE SET NULL,
    department_id UUID REFERENCES edu_department(id) ON DELETE SET NULL,
    major_id UUID REFERENCES edu_major(id) ON DELETE SET NULL,
    primary_class_id UUID REFERENCES edu_class(id) ON DELETE SET NULL,
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE TABLE IF NOT EXISTS edu_class_student (
    class_id UUID NOT NULL REFERENCES edu_class(id) ON DELETE CASCADE,
    student_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    status VARCHAR(40) NOT NULL DEFAULT 'INVITED_PENDING_STUDENT',
    source VARCHAR(40) NOT NULL DEFAULT 'TEACHER_INVITE',
    invited_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    reviewed_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    request_message TEXT,
    response_message TEXT,
    requested_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    responded_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (class_id, student_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_class_student_student
    ON edu_class_student (student_id, class_id);

CREATE INDEX IF NOT EXISTS idx_edu_class_student_status
    ON edu_class_student (class_id, status, requested_at DESC);

CREATE TABLE IF NOT EXISTS edu_class_teacher (
    class_id UUID NOT NULL REFERENCES edu_class(id) ON DELETE CASCADE,
    teacher_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role_label VARCHAR(80),
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (class_id, teacher_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_class_teacher_teacher
    ON edu_class_teacher (teacher_id, class_id);
