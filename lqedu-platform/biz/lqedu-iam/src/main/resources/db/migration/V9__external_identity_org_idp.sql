-- external_identity 的组织/身份源维度迁移 [TD-7.4.5 / TD-10.3.1]
-- 顺序：加列 -> 补齐旧飞书绑定 -> 飞书/其它协议回填 -> 冲突清单 -> 生成 iam_user_org -> 新唯一键 -> 删除旧唯一约束。
-- 回填不删除任何身份；无法确认或冲突的记录保留原 user_id，organization_id/idp_id 置空并写入
-- iam_identity_migration_issue，等待人工确认后再收紧非空约束。

ALTER TABLE external_identity ADD COLUMN IF NOT EXISTS organization_id UUID;
ALTER TABLE external_identity ADD COLUMN IF NOT EXISTS idp_id UUID;

CREATE INDEX IF NOT EXISTS ix_external_identity_org_idp
    ON external_identity (organization_id, idp_id);

CREATE TABLE IF NOT EXISTS iam_user_org (
    user_id         UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE RESTRICT,
    member_no       VARCHAR(120),
    status          VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                    CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
    joined_at       TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    updated_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, organization_id)
);

CREATE TABLE IF NOT EXISTS iam_user_org_role (
    user_id         UUID NOT NULL,
    organization_id UUID NOT NULL,
    role            VARCHAR(32) NOT NULL,
    created_at      TIMESTAMPTZ NOT NULL DEFAULT NOW(),
    PRIMARY KEY (user_id, organization_id, role),
    FOREIGN KEY (user_id, organization_id)
        REFERENCES iam_user_org(user_id, organization_id) ON DELETE CASCADE
);

CREATE TABLE IF NOT EXISTS iam_identity_migration_issue (
    id                   BIGSERIAL PRIMARY KEY,
    external_identity_id UUID NOT NULL REFERENCES external_identity(id) ON DELETE CASCADE,
    reason               TEXT NOT NULL,
    created_at           TIMESTAMPTZ NOT NULL DEFAULT NOW()
);

CREATE INDEX IF NOT EXISTS ix_iam_identity_migration_issue_identity
    ON iam_identity_migration_issue (external_identity_id);

-- 旧飞书绑定补齐：V1 之后的增量只写在 feishu_identity 时，先复制到 external_identity。
-- 能匹配到飞书身份源就直接带组织/身份源维度；匹配不到则保留 NULL，进入待确认清单。
WITH active_feishu AS (
    SELECT i.id AS idp_id,
           i.organization_id,
           i.priority,
           COALESCE(i.config_json ->> 'tenantKey', i.config_json ->> 'tenant_key') AS tenant_key
      FROM iam_org_idp i
      JOIN iam_organization o ON o.id = i.organization_id AND o.status = 'ACTIVE'
     WHERE i.type = 'FEISHU'
       AND i.enabled = TRUE
), feishu_count AS (
    SELECT COUNT(*) AS total FROM active_feishu
), missing AS (
    SELECT f.user_id,
           m.organization_id,
           m.idp_id,
           f.open_id AS external_subject_id,
           f.feishu_user_id,
           f.open_id,
           f.union_id,
           f.tenant_key,
           f.employee_no,
           f.raw_profile,
           f.created_at,
           f.updated_at
      FROM feishu_identity f
      CROSS JOIN feishu_count c
      LEFT JOIN LATERAL (
          SELECT i.organization_id, i.idp_id
            FROM active_feishu i
           WHERE (i.tenant_key IS NOT NULL AND i.tenant_key = f.tenant_key)
              OR (c.total = 1 AND (f.tenant_key IS NULL OR i.tenant_key IS NULL))
           ORDER BY CASE WHEN i.tenant_key IS NOT NULL AND i.tenant_key = f.tenant_key
                         THEN 0 ELSE 1 END,
                    i.priority,
                    i.idp_id
           LIMIT 1
      ) m ON TRUE
     WHERE f.open_id IS NOT NULL
       AND NOT EXISTS (
           SELECT 1
             FROM external_identity e
            WHERE lower(e.provider) = 'feishu'
              AND (
                  e.external_subject_id = f.open_id
               OR (f.open_id IS NOT NULL AND e.open_id = f.open_id)
               OR (f.feishu_user_id IS NOT NULL AND e.provider_user_id = f.feishu_user_id)
               OR (f.union_id IS NOT NULL AND e.union_id = f.union_id)
              )
       )
)
INSERT INTO external_identity (
    id, user_id, organization_id, idp_id, provider, external_subject_id,
    provider_user_id, open_id, union_id, tenant_key, employee_no,
    display_label, raw_profile, status, created_at, updated_at
)
SELECT gen_random_uuid(),
       user_id,
       organization_id,
       idp_id,
       'feishu',
       external_subject_id,
       feishu_user_id,
       open_id,
       union_id,
       tenant_key,
       employee_no,
       '飞书',
       raw_profile,
       'BOUND',
       created_at,
       updated_at
  FROM missing;

-- 飞书：优先用 tenant_key 精确匹配 IAM 身份源配置；只有一个飞书身份源时作为单应用兜底。
WITH active_feishu AS (
    SELECT i.id AS idp_id,
           i.organization_id,
           i.priority,
           COALESCE(i.config_json ->> 'tenantKey', i.config_json ->> 'tenant_key') AS tenant_key
      FROM iam_org_idp i
      JOIN iam_organization o ON o.id = i.organization_id AND o.status = 'ACTIVE'
     WHERE i.type = 'FEISHU'
       AND i.enabled = TRUE
), feishu_count AS (
    SELECT COUNT(*) AS total FROM active_feishu
), candidates AS (
    SELECT e.id,
           f.organization_id,
           f.idp_id,
           ROW_NUMBER() OVER (
               PARTITION BY e.id
               ORDER BY CASE WHEN f.tenant_key IS NOT NULL AND f.tenant_key = e.tenant_key
                             THEN 0 ELSE 1 END,
                        f.priority,
                        f.idp_id
           ) AS rn
      FROM external_identity e
      CROSS JOIN feishu_count c
      JOIN active_feishu f
        ON (f.tenant_key IS NOT NULL AND f.tenant_key = e.tenant_key)
        OR (c.total = 1 AND (e.tenant_key IS NULL OR f.tenant_key IS NULL))
     WHERE lower(e.provider) = 'feishu'
       AND e.organization_id IS NULL
       AND e.idp_id IS NULL
)
UPDATE external_identity e
   SET organization_id = c.organization_id,
       idp_id = c.idp_id
  FROM candidates c
 WHERE c.id = e.id
   AND c.rn = 1;

-- 其它协议：只有该 provider 唯一对应一个启用身份源时才自动回填；多候选留给人工确认。
WITH active_idps AS (
    SELECT lower(i.type) AS provider,
           i.id AS idp_id,
           i.organization_id,
           i.priority
      FROM iam_org_idp i
      JOIN iam_organization o ON o.id = i.organization_id AND o.status = 'ACTIVE'
     WHERE i.enabled = TRUE
), candidates AS (
    SELECT e.id,
           a.organization_id,
           a.idp_id,
           ROW_NUMBER() OVER (PARTITION BY e.id ORDER BY a.priority, a.idp_id) AS rn,
           COUNT(*) OVER (PARTITION BY e.id) AS candidate_count
      FROM external_identity e
      JOIN active_idps a ON a.provider = lower(e.provider)
     WHERE lower(e.provider) <> 'feishu'
       AND e.organization_id IS NULL
       AND e.idp_id IS NULL
)
UPDATE external_identity e
   SET organization_id = c.organization_id,
       idp_id = c.idp_id
  FROM candidates c
 WHERE c.id = e.id
   AND c.rn = 1
   AND c.candidate_count = 1;

-- 重复绑定：保留最早一条，其余置空并进入人工确认清单，不静默删除。
WITH ranked AS (
    SELECT id,
           organization_id,
           idp_id,
           external_subject_id,
           ROW_NUMBER() OVER (
               PARTITION BY organization_id, idp_id, external_subject_id
               ORDER BY created_at, id
           ) AS rn
      FROM external_identity
     WHERE organization_id IS NOT NULL
       AND idp_id IS NOT NULL
), duplicates AS (
    SELECT id FROM ranked WHERE rn > 1
)
INSERT INTO iam_identity_migration_issue(external_identity_id, reason)
SELECT id, '同一组织/身份源下 external_subject_id 重复，已保留最早绑定' FROM duplicates;

WITH ranked AS (
    SELECT id,
           organization_id,
           idp_id,
           external_subject_id,
           ROW_NUMBER() OVER (
               PARTITION BY organization_id, idp_id, external_subject_id
               ORDER BY created_at, id
           ) AS rn
      FROM external_identity
     WHERE organization_id IS NOT NULL
       AND idp_id IS NOT NULL
), duplicates AS (
    SELECT id FROM ranked WHERE rn > 1
)
UPDATE external_identity e
   SET organization_id = NULL,
       idp_id = NULL
  FROM duplicates d
 WHERE e.id = d.id;

-- 仍未回填的记录进入“待确认组织”清单。
INSERT INTO iam_identity_migration_issue(external_identity_id, reason)
SELECT e.id, '无法确认组织/身份源，待人工确认'
  FROM external_identity e
 WHERE (e.organization_id IS NULL OR e.idp_id IS NULL)
   AND NOT EXISTS (
       SELECT 1 FROM iam_identity_migration_issue x
        WHERE x.external_identity_id = e.id
   );

-- 由已回填的身份生成组织成员关系。
INSERT INTO iam_user_org(user_id, organization_id, member_no, status)
SELECT DISTINCT ON (e.user_id, e.organization_id)
       e.user_id,
       e.organization_id,
       e.employee_no,
       'ACTIVE'
  FROM external_identity e
 WHERE e.organization_id IS NOT NULL
   AND e.idp_id IS NOT NULL
 ORDER BY e.user_id, e.organization_id, e.created_at, e.id
ON CONFLICT (user_id, organization_id) DO NOTHING;

INSERT INTO iam_user_org_role(user_id, organization_id, role)
SELECT uo.user_id, uo.organization_id, r.role
  FROM iam_user_org uo
  JOIN app_user_role r ON r.user_id = uo.user_id
ON CONFLICT (user_id, organization_id, role) DO NOTHING;

-- 删除旧的 provider 维度唯一约束（约束名以实际库为准）。
DO $$
DECLARE
    constraint_name text;
BEGIN
    FOR constraint_name IN
        SELECT conname
          FROM pg_constraint
         WHERE conrelid = 'external_identity'::regclass
           AND contype = 'u'
           AND pg_get_constraintdef(oid) LIKE 'UNIQUE (provider, external_subject_id)%'
    LOOP
        EXECUTE format('ALTER TABLE external_identity DROP CONSTRAINT %I', constraint_name);
    END LOOP;
END $$;

DROP INDEX IF EXISTS uk_external_identity_provider_user_id;
DROP INDEX IF EXISTS uk_external_identity_provider_open_id;
DROP INDEX IF EXISTS uk_external_identity_provider_union_id;

CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_org_idp_subject
    ON external_identity (organization_id, idp_id, external_subject_id)
    WHERE organization_id IS NOT NULL AND idp_id IS NOT NULL;

-- 过渡期保留 null 维度旧记录的 provider 唯一性；新登录不再写 null 维度。
CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_legacy_provider_subject
    ON external_identity (provider, external_subject_id)
    WHERE organization_id IS NULL AND idp_id IS NULL;

CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_org_idp_provider_user_id
    ON external_identity (organization_id, idp_id, provider_user_id)
    WHERE organization_id IS NOT NULL AND idp_id IS NOT NULL AND provider_user_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_org_idp_open_id
    ON external_identity (organization_id, idp_id, open_id)
    WHERE organization_id IS NOT NULL AND idp_id IS NOT NULL AND open_id IS NOT NULL;
CREATE UNIQUE INDEX IF NOT EXISTS uk_external_identity_org_idp_union_id
    ON external_identity (organization_id, idp_id, union_id)
    WHERE organization_id IS NOT NULL AND idp_id IS NOT NULL AND union_id IS NOT NULL;
