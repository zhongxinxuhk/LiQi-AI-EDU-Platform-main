-- 教务班级与课程机构域多租户隔离字段
ALTER TABLE edu_class
    ADD COLUMN IF NOT EXISTS organization_id UUID;

UPDATE edu_class
   SET organization_id = school_id
 WHERE organization_id IS NULL
   AND school_id IS NOT NULL;

CREATE INDEX IF NOT EXISTS idx_edu_class_org_tenant
    ON edu_class (organization_id, status);

ALTER TABLE edu_course
    ADD COLUMN IF NOT EXISTS organization_id UUID;

CREATE INDEX IF NOT EXISTS idx_edu_course_org_tenant
    ON edu_course (organization_id, status);
