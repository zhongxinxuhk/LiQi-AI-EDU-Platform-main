-- 教务课程目录、教学大纲章节、课程-班级关联与真实课表排课
CREATE TABLE IF NOT EXISTS edu_course (
    id UUID PRIMARY KEY,
    code VARCHAR(80) NOT NULL UNIQUE,
    title VARCHAR(200) NOT NULL,
    semester VARCHAR(64) NOT NULL DEFAULT '2026-Autumn',
    credits NUMERIC(4, 1) NOT NULL DEFAULT 3.0,
    hours INTEGER NOT NULL DEFAULT 48,
    description TEXT,
    teacher_id UUID,
    status VARCHAR(32) NOT NULL DEFAULT 'PUBLISHED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_course_status_semester
    ON edu_course (status, semester, updated_at DESC);

CREATE TABLE IF NOT EXISTS edu_course_class (
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    class_id UUID NOT NULL REFERENCES edu_class(id) ON DELETE CASCADE,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (course_id, class_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_course_class_class
    ON edu_course_class (class_id, course_id);

CREATE TABLE IF NOT EXISTS edu_course_chapter (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    sort_order INTEGER NOT NULL DEFAULT 1,
    title VARCHAR(200) NOT NULL,
    summary TEXT,
    lab_template_id VARCHAR(120),
    resource_url TEXT,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_course_chapter_course
    ON edu_course_chapter (course_id, sort_order ASC);

CREATE TABLE IF NOT EXISTS edu_course_schedule (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    class_id UUID REFERENCES edu_class(id) ON DELETE CASCADE,
    teacher_id UUID,
    weekday INTEGER NOT NULL,
    slot_index INTEGER NOT NULL,
    start_week INTEGER NOT NULL DEFAULT 1,
    end_week INTEGER NOT NULL DEFAULT 16,
    room VARCHAR(120) NOT NULL,
    semester VARCHAR(64) NOT NULL DEFAULT '2026-Autumn',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_course_schedule_lookup
    ON edu_course_schedule (semester, weekday, slot_index);

CREATE INDEX IF NOT EXISTS idx_edu_course_schedule_class
    ON edu_course_schedule (class_id, weekday, slot_index);
