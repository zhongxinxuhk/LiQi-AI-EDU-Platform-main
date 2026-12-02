-- 今日校园登录适配器纳入组织身份源模型 [TD-7.4.4 / TD-7.4.6]
ALTER TABLE iam_org_idp DROP CONSTRAINT IF EXISTS iam_org_idp_type_check;
ALTER TABLE iam_org_idp ADD CONSTRAINT iam_org_idp_type_check
    CHECK (type IN ('FEISHU','WECOM','TODAY_CAMPUS','CAS','OIDC','SAML','LDAP'));