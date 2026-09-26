-- P1-1 课程章节与资源：章节树 + 资源（含版本）
CREATE TABLE IF NOT EXISTS edu_course_chapter (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    parent_id UUID REFERENCES edu_course_chapter(id) ON DELETE CASCADE,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    sort_order INTEGER NOT NULL DEFAULT 0,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_course_chapter_course
    ON edu_course_chapter (course_id, sort_order);

CREATE INDEX IF NOT EXISTS idx_edu_course_chapter_parent
    ON edu_course_chapter (parent_id, sort_order);

-- 资源：相同文件的新版本共用 group_id，保留历史版本（version/is_latest），
-- url 预留 MinIO 对象存储接入点，现阶段保存元数据 + 可选外链。
CREATE TABLE IF NOT EXISTS edu_course_resource (
    id UUID PRIMARY KEY,
    group_id UUID NOT NULL,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    chapter_id UUID REFERENCES edu_course_chapter(id) ON DELETE SET NULL,
    title VARCHAR(200) NOT NULL,
    type VARCHAR(32) NOT NULL DEFAULT 'DOC',
    file_name VARCHAR(255),
    mime_type VARCHAR(128),
    size_bytes BIGINT NOT NULL DEFAULT 0,
    url TEXT,
    version INTEGER NOT NULL DEFAULT 1,
    is_latest BOOLEAN NOT NULL DEFAULT TRUE,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_course_resource_course
    ON edu_course_resource (course_id, chapter_id, created_at DESC);

CREATE INDEX IF NOT EXISTS idx_edu_course_resource_group
    ON edu_course_resource (group_id, version DESC);