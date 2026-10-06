-- 第 4 期子束 2：竞赛项目（学生端 `/student/competition` 的数据源）
-- 规则依据：《第 4 期业务规则确认单》已于 2026-10-06 按推荐确认 ——
--   B1 个人 + 团队都支持（min/max_team_size；报名存队长 + 成员名单 JSONB）；
--   B2 报名自动通过（提交即 REGISTERED，status 枚举预留审核流后补）；
--   B3 作品表建表备用、本期不开放提交（标题 / 说明 / 链接 + 评审结果字段）；
--   B4 单轮评审（打分 / 排名 / 获奖落作品表；评审执行链路未接入）。
-- 可见性：竞赛为校级 / 平台级活动，无草稿态、无班级维度 —— 列表即学生对
--   全部竞赛的可见集合（对照考试「课程 ↔ 班级」绑定过滤）。
-- 策略：只建表，不写入任何种子 / 演示数据 —— 空表在页面上呈现空态，绝不以假竞赛填充。

CREATE TABLE IF NOT EXISTS edu_competition (
    id UUID PRIMARY KEY,
    title VARCHAR(200) NOT NULL,
    description TEXT,
    status VARCHAR(16) NOT NULL DEFAULT 'REGISTERING',
    min_team_size INTEGER NOT NULL DEFAULT 1,
    max_team_size INTEGER NOT NULL DEFAULT 1,
    register_deadline TIMESTAMPTZ,
    created_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT edu_competition_status_check CHECK (status IN ('REGISTERING', 'ONGOING', 'ENDED')),
    CONSTRAINT edu_competition_team_size_check CHECK (min_team_size >= 1 AND max_team_size >= min_team_size)
);

CREATE INDEX IF NOT EXISTS idx_edu_competition_status
    ON edu_competition (status, register_deadline);

CREATE TABLE IF NOT EXISTS edu_competition_registration (
    id UUID PRIMARY KEY,
    competition_id UUID NOT NULL REFERENCES edu_competition(id) ON DELETE CASCADE,
    leader_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    members JSONB NOT NULL DEFAULT '[]'::jsonb,
    status VARCHAR(16) NOT NULL DEFAULT 'REGISTERED',
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    -- 审核流后补：新增状态时另开迁移扩展 CHECK（只增不改历史迁移）
    CONSTRAINT edu_competition_registration_status_check CHECK (status IN ('REGISTERED')),
    CONSTRAINT edu_competition_registration_members_check CHECK (jsonb_typeof(members) = 'array'),
    CONSTRAINT edu_competition_registration_unique UNIQUE (competition_id, leader_id)
);

CREATE INDEX IF NOT EXISTS idx_edu_competition_registration_leader
    ON edu_competition_registration (leader_id, created_at DESC);

CREATE TABLE IF NOT EXISTS edu_competition_work (
    id UUID PRIMARY KEY,
    competition_id UUID NOT NULL REFERENCES edu_competition(id) ON DELETE CASCADE,
    registration_id UUID REFERENCES edu_competition_registration(id) ON DELETE SET NULL,
    title VARCHAR(200) NOT NULL,
    summary TEXT,
    link TEXT,
    submitted_at TIMESTAMPTZ,
    score NUMERIC(6, 2),
    rank INTEGER,
    award VARCHAR(100),
    reviewed_by UUID REFERENCES app_user(id) ON DELETE SET NULL,
    reviewed_at TIMESTAMPTZ,
    created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    CONSTRAINT edu_competition_work_score_check CHECK (score IS NULL OR score >= 0),
    CONSTRAINT edu_competition_work_rank_check CHECK (rank IS NULL OR rank > 0)
);

CREATE INDEX IF NOT EXISTS idx_edu_competition_work_competition
    ON edu_competition_work (competition_id, created_at);
