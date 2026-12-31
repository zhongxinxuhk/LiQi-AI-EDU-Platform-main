package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.LqeduIamApplication;
import cn.sec.hn.lqedu.common.error.ApiException;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 组织机构注册 + 组织自行维护第三方登录应用凭据 [TD-7.4.2 / TD-10.3]。
 */
@SpringBootTest(classes = LqeduIamApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:iam-org-register;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.security.user.name=test-admin",
        "spring.security.user.password=test-password",
        "lqedu.cors.allowed-origins=http://localhost:3000",
        "lqedu.console.restore-on-startup=false"
})
class OrganizationRegistrationServiceTest {

    @Autowired
    private OrganizationRegistrationService service;

    @Autowired
    private OrganizationAuthService authService;

    @Autowired
    private IamSecretCodec secretCodec;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void organizationRegistersThenMaintainsItsOwnChannelCredentials() {
        Map<String, Object> organization = service.register(
                new OrganizationRegistrationService.OrganizationRequest(
                        "hnu-register", "湖南大学注册组织", "湖大", null,
                        List.of(new OrganizationRegistrationService.DomainRequest("register.example.edu", true))));

        String organizationId = String.valueOf(organization.get("id"));
        assertThat(organization.get("code")).isEqualTo("HNU-REGISTER");
        assertThat(organization.get("status")).isEqualTo("ACTIVE");
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM iam_organization_domain WHERE organization_id = ?",
                Integer.class, java.util.UUID.fromString(organizationId))).isEqualTo(1);

        Map<String, Object> idp = service.upsertIdp(
                organizationId,
                "GitHub",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "GitHub 登录", "REDIRECT", "https://github.com", "client-1", "secret-1",
                        Map.of("authorizationUrl", "https://github.com/login/oauth/authorize"),
                        10, true, true));

        assertThat(idp.get("type")).isEqualTo("GITHUB");
        assertThat(idp.get("has_secret")).isEqualTo(true);
        assertThat(idp.get("is_default")).isEqualTo(true);
        assertThat(service.listIdps(organizationId)).hasSize(1);
        assertThat(service.listIdps(organizationId).get(0)).doesNotContainKey("secret_cipher");

        String cipher = jdbc.queryForObject(
                "SELECT secret_cipher FROM iam_org_idp WHERE organization_id = ? AND type = 'GITHUB'",
                String.class, java.util.UUID.fromString(organizationId));
        assertThat(cipher).isNotEqualTo("secret-1");
        assertThat(secretCodec.decrypt(cipher)).isEqualTo("secret-1");

        Map<String, Object> updated = service.upsertIdp(
                organizationId,
                "GITHUB",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "GitHub 登录", null, null, "client-1", null,
                        Map.of("scopes", "read:user user:email"), 20, true, false));
        assertThat(updated.get("enabled")).isEqualTo(false);
        assertThat(updated.get("priority")).isEqualTo(20);
        assertThat(secretCodec.decrypt(jdbc.queryForObject(
                "SELECT secret_cipher FROM iam_org_idp WHERE organization_id = ? AND type = 'GITHUB'",
                String.class, java.util.UUID.fromString(organizationId)))).isEqualTo("secret-1");

        assertThatThrownBy(() -> service.register(
                new OrganizationRegistrationService.OrganizationRequest(
                        "HNU-REGISTER", "重复组织", null, null, List.of())))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("编码已存在");

        // 机构自助开通超星学习通：APPID、APPKEY 与 AccessToken 均 SM4 加密落库且查询不回显明文
        Map<String, Object> chaoxing = service.upsertIdp(
                organizationId,
                "CHAOXING",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "超星学习通登录", "REDIRECT", "https://auth.chaoxing.com/connect/oauth2/authorize",
                        "cx-org-appid", "cx-org-appkey",
                        Map.of("fid", "1385", "accessToken", "cx-basic-token-plain", "scopes", "snsapi_base"),
                        15, false, true));
        assertThat(chaoxing.get("type")).isEqualTo("CHAOXING");
        assertThat(chaoxing.get("has_secret")).isEqualTo(true);
        @SuppressWarnings("unchecked")
        Map<String, Object> cxConfig = (Map<String, Object>) chaoxing.get("config_json");
        assertThat(cxConfig.get("fid")).isEqualTo("1385");
        assertThat(cxConfig.get("hasAccessToken")).isEqualTo(true);
        assertThat(cxConfig).doesNotContainKeys("accessToken", "accessTokenCipher");

        String rawConfigInDb = jdbc.queryForObject(
                "SELECT CAST(config_json AS VARCHAR) FROM iam_org_idp WHERE organization_id = ? AND type = 'CHAOXING'",
                String.class, java.util.UUID.fromString(organizationId));
        assertThat(rawConfigInDb).doesNotContain("cx-basic-token-plain").contains("accessTokenCipher");

        // 仅更新 fid 时保留原有 APPKEY 与加密的 AccessToken
        Map<String, Object> chaoxingUpdated = service.upsertIdp(
                organizationId,
                "CHAOXING",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "超星学习通登录", null, null, "cx-org-appid", null,
                        Map.of("fid", "2048"), 15, false, true));
        @SuppressWarnings("unchecked")
        Map<String, Object> cxUpdatedCfg = (Map<String, Object>) chaoxingUpdated.get("config_json");
        assertThat(cxUpdatedCfg.get("fid")).isEqualTo("2048");
        assertThat(cxUpdatedCfg.get("hasAccessToken")).isEqualTo(true);
        assertThat(secretCodec.decrypt(jdbc.queryForObject(
                "SELECT secret_cipher FROM iam_org_idp WHERE organization_id = ? AND type = 'CHAOXING'",
                String.class, java.util.UUID.fromString(organizationId)))).isEqualTo("cx-org-appkey");

        // 验证机构同时开通 LDAP / CAS / SAML / OIDC 并可直接走 OrganizationAuthService.authorize
        Map<String, Object> ldap = service.upsertIdp(
                organizationId, "LDAP",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "校园 LDAP", null, "ldaps://ldap.example.edu:636",
                        "cn=readonly,dc=example,dc=edu", "ldap-bind-pass",
                        Map.of("userDnPattern", "uid={username},ou=people,dc=example,dc=edu"),
                        30, false, true));
        assertThat(ldap.get("type")).isEqualTo("LDAP");
        assertThat(ldap.get("mode")).isEqualTo("FORM");
        IdpAuthorizationResponse ldapAuth = authService.authorize(new IdpAuthorizeRequest(
                "HNU-REGISTER", String.valueOf(ldap.get("id")), "https://edu.example/cb", "st-ldap"));
        assertThat(ldapAuth.mode()).isEqualTo("FORM");
        assertThat(ldapAuth.authorizationUrl()).isNull();

        Map<String, Object> cas = service.upsertIdp(
                organizationId, "CAS",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "校园 CAS", "REDIRECT", "https://cas.example.edu/cas", null, null,
                        Map.of("loginUrl", "https://cas.example.edu/cas/login",
                                "validateUrl", "https://cas.example.edu/cas/serviceValidate"),
                        40, false, true));
        IdpAuthorizationResponse casAuth = authService.authorize(new IdpAuthorizeRequest(
                "HNU-REGISTER", String.valueOf(cas.get("id")), "https://edu.example/cb", "st-cas"));
        assertThat(casAuth.mode()).isEqualTo("REDIRECT");
        assertThat(casAuth.authorizationUrl()).startsWith("https://cas.example.edu/cas/login?service=");

        Map<String, Object> saml = service.upsertIdp(
                organizationId, "SAML",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "校园 SAML", "REDIRECT", "https://idp.example.edu/saml2/sso", "https://edu.example/sp", null,
                        Map.of("ssoUrl", "https://idp.example.edu/saml2/sso",
                                "spEntityId", "https://edu.example/sp"),
                        50, false, true));
        IdpAuthorizationResponse samlAuth = authService.authorize(new IdpAuthorizeRequest(
                "HNU-REGISTER", String.valueOf(saml.get("id")), "https://edu.example/cb", "st-saml"));
        assertThat(samlAuth.mode()).isEqualTo("REDIRECT");
        assertThat(samlAuth.authorizationUrl()).contains("SAMLRequest=");

        Map<String, Object> oidc = service.upsertIdp(
                organizationId, "OIDC",
                new OrganizationRegistrationService.IdpCredentialRequest(
                        "校园 OIDC", "REDIRECT", "https://oidc.example.edu", "oidc-client", "oidc-secret",
                        Map.of("issuer", "https://oidc.example.edu",
                                "authorizationUrl", "https://oidc.example.edu/authorize",
                                "tokenUrl", "https://oidc.example.edu/token",
                                "jwksUrl", "https://oidc.example.edu/jwks.json"),
                        60, false, true));
        IdpAuthorizationResponse oidcAuth = authService.authorize(new IdpAuthorizeRequest(
                "HNU-REGISTER", String.valueOf(oidc.get("id")), "https://edu.example/cb", "st-oidc"));
        assertThat(oidcAuth.mode()).isEqualTo("REDIRECT");
        assertThat(oidcAuth.authorizationUrl())
                .startsWith("https://oidc.example.edu/authorize?")
                .contains("code_challenge=")
                .contains("nonce=");
    }
}
