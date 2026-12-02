-- 今日校园历史外部身份回填 [TD-7.4.5]
-- V9 按 type/provider 同名匹配；TODAY_CAMPUS 与 today-campus 大小写/分隔符不同，单独补齐。
WITH active_idps AS (
    SELECT i.id AS idp_id,
           i.organization_id,
           i.priority,
           COALESCE(i.config_json ->> 'tenantCode', i.config_json ->> 'tenant_code') AS tenant_key
      FROM iam_org_idp i
      JOIN iam_organization o ON o.id = i.organization_id AND o.status = 'ACTIVE'
     WHERE i.enabled = TRUE
       AND i.type = 'TODAY_CAMPUS'
), totals AS (
    SELECT COUNT(*) AS total FROM active_idps
), candidates AS (
    SELECT e.id,
           a.organization_id,
           a.idp_id,
           ROW_NUMBER() OVER (
               PARTITION BY e.id
               ORDER BY CASE WHEN a.tenant_key IS NOT NULL AND a.tenant_key = e.tenant_key
                             THEN 0 ELSE 1 END,
                        a.priority,
                        a.idp_id
           ) AS rn,
           COUNT(*) OVER (PARTITION BY e.id) AS candidate_count
      FROM external_identity e
      CROSS JOIN totals t
      JOIN active_idps a
        ON (a.tenant_key IS NOT NULL AND a.tenant_key = e.tenant_key)
        OR (t.total = 1 AND (e.tenant_key IS NULL OR a.tenant_key IS NULL))
     WHERE lower(e.provider) = 'today-campus'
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

-- 由新回填的今日校园身份生成组织成员关系。
INSERT INTO iam_user_org(user_id, organization_id, member_no, status)
SELECT DISTINCT ON (e.user_id, e.organization_id)
       e.user_id,
       e.organization_id,
       e.employee_no,
       'ACTIVE'
  FROM external_identity e
 WHERE lower(e.provider) = 'today-campus'
   AND e.organization_id IS NOT NULL
   AND e.idp_id IS NOT NULL
 ORDER BY e.user_id, e.organization_id, e.created_at, e.id
ON CONFLICT (user_id, organization_id) DO NOTHING;

INSERT INTO iam_user_org_role(user_id, organization_id, role)
SELECT uo.user_id, uo.organization_id, r.role
  FROM iam_user_org uo
  JOIN app_user_role r ON r.user_id = uo.user_id
ON CONFLICT (user_id, organization_id, role) DO NOTHING;

-- 已回填成功的今日校园身份，清掉 V9 留下的“无法确认”待确认项。
DELETE FROM iam_identity_migration_issue x
USING external_identity e
WHERE x.external_identity_id = e.id
  AND lower(e.provider) = 'today-campus'
  AND e.organization_id IS NOT NULL
  AND e.idp_id IS NOT NULL;

INSERT INTO iam_identity_migration_issue(external_identity_id, reason)
SELECT e.id, '今日校园身份存在多个候选身份源或租户不匹配，待人工确认'
  FROM external_identity e
 WHERE lower(e.provider) = 'today-campus'
   AND (e.organization_id IS NULL OR e.idp_id IS NULL)
   AND NOT EXISTS (
       SELECT 1 FROM iam_identity_migration_issue x
        WHERE x.external_identity_id = e.id
   );
