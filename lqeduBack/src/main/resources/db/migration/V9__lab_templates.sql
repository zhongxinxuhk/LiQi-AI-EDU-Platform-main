-- P1-2 实验模板 / 镜像 / 数据集（接口预留 + Mock：docker_ref/bucket_ref 预留容器与对象存储接入点）
CREATE TABLE IF NOT EXISTS edu_lab_image (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    tag VARCHAR(100) NOT NULL DEFAULT 'latest',
    framework VARCHAR(120),
    docker_ref TEXT,
    description TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_lab_image_status
    ON edu_lab_image (status, updated_at DESC);

CREATE TABLE IF NOT EXISTS edu_dataset (
    id UUID PRIMARY KEY,
    name VARCHAR(160) NOT NULL,
    scope VARCHAR(32) NOT NULL DEFAULT 'COURSE',
    course_id UUID REFERENCES edu_course(id) ON DELETE CASCADE,
    version INTEGER NOT NULL DEFAULT 1,
    bucket_ref TEXT,
    description TEXT,
    owner_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_dataset_course
    ON edu_dataset (course_id, status);

CREATE TABLE IF NOT EXISTS edu_experiment_template (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    chapter_id UUID REFERENCES edu_course_chapter(id) ON DELETE SET NULL,
    title VARCHAR(200) NOT NULL,
    type VARCHAR(32) NOT NULL DEFAULT 'CODING',
    image_id UUID REFERENCES edu_lab_image(id) ON DELETE SET NULL,
    dataset_id UUID REFERENCES edu_dataset(id) ON DELETE SET NULL,
    cpu_milli INTEGER NOT NULL DEFAULT 1000,
    memory_mb INTEGER NOT NULL DEFAULT 2048,
    gpu INTEGER NOT NULL DEFAULT 0,
    instructions TEXT,
    status VARCHAR(32) NOT NULL DEFAULT 'DRAFT',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS idx_edu_experiment_template_course
    ON edu_experiment_template (course_id, status, updated_at DESC);