-- 通用 OAuth2 身份源类型。CAS/OIDC/SAML 适配器已存在；OAuth2 先开放配置面，
-- 运行期适配器由后续身份源迭代接入，不影响既有 FEISHU/CAS/OIDC/SAML 登录。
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
    CHECK (type IN ('FEISHU','WECOM','TODAY_CAMPUS','CAS','OAUTH2','OIDC','SAML','LDAP'));
