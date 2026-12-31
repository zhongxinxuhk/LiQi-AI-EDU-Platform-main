package cn.sec.hn.lqedu.iam;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 组织快照表兜底初始化。
 *
 * <p>Flyway 默认关闭时保证开发/单机环境可直接接收控制台快照；正式迁移见
 * {@code V8__iam_organizations.sql}。部分唯一索引由正式迁移创建，服务层同时校验
 * 主域名和默认身份源不变量。</p>
 */
@Component
public class OrganizationSchemaInitializer implements InitializingBean {

    private final JdbcTemplate jdbcTemplate;

    public OrganizationSchemaInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void afterPropertiesSet() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_setting (
                    setting_key VARCHAR(120) PRIMARY KEY,
                    setting_value TEXT NOT NULL,
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_organization (
                    id UUID PRIMARY KEY,
                    channel_id VARCHAR(160) UNIQUE,
                    code VARCHAR(80) NOT NULL UNIQUE,
                    name VARCHAR(200) NOT NULL,
                    short_name VARCHAR(120),
                    unified_social_credit_code VARCHAR(64) UNIQUE,
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                        CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_organization_domain (
                    id UUID PRIMARY KEY,
                    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
                    domain VARCHAR(255) NOT NULL UNIQUE,
                    is_primary BOOLEAN NOT NULL DEFAULT FALSE,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS ix_iam_organization_domain_org
                    ON iam_organization_domain(organization_id)
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_org_idp (
                    id UUID PRIMARY KEY,
                    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
                    channel_id VARCHAR(160) UNIQUE,
                    name VARCHAR(160) NOT NULL,
                    type VARCHAR(32) NOT NULL
                        CHECK (type IN ('FEISHU','WECOM','TODAY_CAMPUS','CHAOXING','CAS','OAUTH2','OIDC','SAML','LDAP',
                                        'GITHUB','GITEE','DOUYIN','ALIPAY','MODELSCOPE')),
                    mode VARCHAR(16) NOT NULL DEFAULT 'REDIRECT'
                        CHECK (mode IN ('REDIRECT','FORM')),
                    endpoint TEXT,
                    client_id VARCHAR(200),
                    secret_cipher TEXT,
                    config_json JSONB,
                    priority SMALLINT NOT NULL DEFAULT 100 CHECK (priority >= 0),
                    is_default BOOLEAN NOT NULL DEFAULT FALSE,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                    UNIQUE (organization_id, name)
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS ix_iam_org_idp_org_priority
                    ON iam_org_idp(organization_id, priority, id)
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_oidc_auth_request (
                    state_hash VARCHAR(64) PRIMARY KEY,
                    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE CASCADE,
                    idp_id UUID NOT NULL REFERENCES iam_org_idp(id) ON DELETE CASCADE,
                    redirect_uri TEXT NOT NULL,
                    nonce VARCHAR(128) NOT NULL,
                    code_verifier_cipher TEXT NOT NULL,
                    code_challenge VARCHAR(128) NOT NULL,
                    expires_at TIMESTAMP WITH TIME ZONE NOT NULL,
                    consumed_at TIMESTAMP WITH TIME ZONE,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS ix_iam_oidc_auth_request_org
                    ON iam_oidc_auth_request(organization_id, idp_id)
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS ix_iam_oidc_auth_request_expiry
                    ON iam_oidc_auth_request(expires_at)
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_org_sync (
                    id SMALLINT PRIMARY KEY CHECK (id = 1),
                    synced_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_user_org (
                    user_id UUID NOT NULL,
                    organization_id UUID NOT NULL REFERENCES iam_organization(id) ON DELETE RESTRICT,
                    member_no VARCHAR(120),
                    status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE'
                        CHECK (status IN ('ACTIVE','DISABLED','PENDING')),
                    joined_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                    PRIMARY KEY (user_id, organization_id)
                )
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_user_org_role (
                    user_id UUID NOT NULL,
                    organization_id UUID NOT NULL,
                    role VARCHAR(32) NOT NULL,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                    PRIMARY KEY (user_id, organization_id, role),
                    FOREIGN KEY (user_id, organization_id)
                        REFERENCES iam_user_org(user_id, organization_id) ON DELETE CASCADE
                )
                """);
    }
}