-- 扩展组织身份源类型约束：加入内置学习通（CHAOXING）。
DO $$
DECLARE
    constraint_name text;
BEGIN
    FOR constraint_name IN
        SELECT conname
          FROM pg_constraint
         WHERE conrelid = 'iam_org_idp'::regclass
           AND contype = 'c'
           AND pg_get_constraintdef(oid) LIKE '%type%FEISHU%'
    LOOP
        EXECUTE format('ALTER TABLE iam_org_idp DROP CONSTRAINT %I', constraint_name);
    END LOOP;
END $$;

ALTER TABLE iam_org_idp
    ADD CONSTRAINT iam_org_idp_type_check
    CHECK (type IN (
        'FEISHU', 'WECOM', 'TODAY_CAMPUS', 'CHAOXING', 'CAS', 'OAUTH2', 'OIDC', 'SAML', 'LDAP',
        'GITHUB', 'GITEE', 'DOUYIN', 'ALIPAY', 'MODELSCOPE'
    ));
