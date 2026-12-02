-- 第三方登录渠道类型：渠道目录由控制台维护，组织应用凭据由组织通过 IAM 维护。
-- 运行期适配器按 type 选择；未接入适配器的渠道仍可保存配置，但不会静默降级。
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
        'FEISHU', 'WECOM', 'TODAY_CAMPUS', 'CAS', 'OAUTH2', 'OIDC', 'SAML', 'LDAP',
        'GITHUB', 'GITEE', 'DOUYIN', 'ALIPAY', 'MODELSCOPE'
    ));
