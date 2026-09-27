-- 平台通用模块：用户偏好 + 课表
-- 策略：只沉淀「用户真实操作产生的数据」。本迁移不写入任何种子 / 演示数据，
--       避免以假数据冒充业务数据（对应实施方案 §七.3「空数据有明确空态」）。

-- A. 用户偏好
--    键值对结构：value 用 JSONB 承载布尔开关与枚举字符串两类取值。
--    偏好键由后端白名单约束（见 PreferenceService），不在库层放开任意键，
--    因此这里用 (user_id, pref_key) 组合主键，与既有联结表约定一致。
CREATE TABLE IF NOT EXISTS app_user_preference (
    user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    pref_key VARCHAR(80) NOT NULL,
    value JSONB NOT NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, pref_key)
);

-- 反向查询（按偏好键统计 / 批量筛选用户）用
CREATE INDEX IF NOT EXISTS idx_app_user_preference_key
    ON app_user_preference (pref_key);

-- B. 课表时段
--    一条记录 = 一次排课（课程 + 可选班级 + 教师 + 星期 + 节次 + 教室 + 周次区间）。
--    class_id 为空表示「整门课程统一排课」，非空表示「仅该班级」；
--    查询时按当前教学周过滤 start_week <= week <= end_week。
CREATE TABLE IF NOT EXISTS edu_schedule_slot (
    id UUID PRIMARY KEY,
    course_id UUID NOT NULL REFERENCES edu_course(id) ON DELETE CASCADE,
    class_id UUID REFERENCES edu_class(id) ON DELETE CASCADE,
    teacher_id UUID REFERENCES app_user(id) ON DELETE SET NULL,
    weekday SMALLINT NOT NULL,
    period SMALLINT NOT NULL,
    room VARCHAR(120),
    start_week SMALLINT NOT NULL DEFAULT 1,
    end_week SMALLINT NOT NULL DEFAULT 20,
    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT chk_schedule_weekday CHECK (weekday BETWEEN 1 AND 7),
    CONSTRAINT chk_schedule_period CHECK (period BETWEEN 1 AND 12),
    CONSTRAINT chk_schedule_week_range CHECK (start_week <= end_week)
);

-- 课表渲染：按星期 + 节次排序取整周
CREATE INDEX IF NOT EXISTS idx_edu_schedule_slot_weekday
    ON edu_schedule_slot (weekday, period);

-- 按课程 / 按班级取排课
CREATE INDEX IF NOT EXISTS idx_edu_schedule_slot_course
    ON edu_schedule_slot (course_id, status);

CREATE INDEX IF NOT EXISTS idx_edu_schedule_slot_class
    ON edu_schedule_slot (class_id, status);
