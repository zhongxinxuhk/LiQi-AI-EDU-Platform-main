-- IAM 机构域账户模型、严格单角色互斥唯一索引、权限提升审批单与域邀请表

ALTER TABLE app_user
    ADD COLUMN IF NOT EXISTS token_version INTEGER NOT NULL DEFAULT 1;

ALTER TABLE app_user
    ADD COLUMN IF NOT EXISTS is_platform_admin BOOLEAN NOT NULL DEFAULT FALSE;

UPDATE app_user
   SET is_platform_admin = TRUE
 WHERE id = '00000000-0000-0000-0000-000000000001';

-- 存量根管理员收敛为单一 admin 角色，满足单用户单角色互斥原则
DELETE FROM app_user_role
 WHERE user_id = '00000000-0000-0000-0000-000000000001'
   AND role <> 'admin';

ALTER TABLE iam_organization
    ADD COLUMN IF NOT EXISTS owner_user_id UUID REFERENCES app_user(id) ON DELETE SET NULL;

CREATE TABLE IF NOT EXISTS iam_org_member (
    id              UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    role            VARCHAR(32) NOT NULL
                    CHECK (role IN ('ORG_OWNER', 'ORG_ADMIN', 'TEACHER', 'STUDENT')),
    status          VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE', 'MIGRATED', 'LEFT', 'FROZEN')),
    member_no       VARCHAR(120),
    department_name VARCHAR(160),
    joined_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    ended_at        TIMESTAMPTZ,
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

-- 物理层单角色互斥铁律：同一自然人账号在任意时刻最多只能存在 1 条 ACTIVE 机构域角色
CREATE UNIQUE INDEX IF NOT EXISTS uk_iam_org_member_single_active_user
    ON iam_org_member (user_id)
    WHERE status = 'ACTIVE';

-- 每个机构域同时最多只能有 1 位 ACTIVE 域主
CREATE UNIQUE INDEX IF NOT EXISTS uk_iam_org_member_single_active_owner
    ON iam_org_member (organization_id)
    WHERE role = 'ORG_OWNER' AND status = 'ACTIVE';

CREATE INDEX IF NOT EXISTS ix_iam_org_member_org_role
    ON iam_org_member (organization_id, role, status);

CREATE TABLE IF NOT EXISTS iam_role_transition_request (
    id              UUID PRIMARY KEY,
    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
    user_id         UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    from_role       VARCHAR(32) NOT NULL,
    to_role         VARCHAR(32) NOT NULL
                    CHECK (to_role IN ('ORG_OWNER', 'ORG_ADMIN', 'TEACHER')),
    reason          TEXT,
    evidence_url    TEXT,
    status          VARCHAR(32) NOT NULL DEFAULT 'PENDING'
                    CHECK (status IN ('PENDING', 'APPROVED', 'REJECTED', 'CANCELLED')),
    reviewer_id     UUID REFERENCES app_user(id) ON DELETE SET NULL,
    review_comment  TEXT,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    reviewed_at     TIMESTAMPTZ
);

CREATE INDEX IF NOT EXISTS ix_iam_role_transition_org_status
    ON iam_role_transition_request (organization_id, status, created_at DESC);

CREATE TABLE IF NOT EXISTS iam_org_invitation (
    id                      UUID PRIMARY KEY,
    organization_id         UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
    invite_type             VARCHAR(32) NOT NULL
                            CHECK (invite_type IN ('ORG_ADMIN', 'TEACHER', 'STUDENT', 'CLASS_JOIN')),
    target_class_id         UUID,
    invite_code             VARCHAR(80) NOT NULL UNIQUE,
    target_email_or_mobile  VARCHAR(180),
    created_by              UUID REFERENCES app_user(id) ON DELETE SET NULL,
    max_uses                INTEGER NOT NULL DEFAULT 1,
    used_count              INTEGER NOT NULL DEFAULT 0,
    expires_at              TIMESTAMPTZ,
    status                  VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                            CHECK (status IN ('ACTIVE', 'EXHAUSTED', 'REVOKED', 'EXPIRED')),
    created_at              TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS ix_iam_org_invitation_org_type
    ON iam_org_invitation (organization_id, invite_type, status);
