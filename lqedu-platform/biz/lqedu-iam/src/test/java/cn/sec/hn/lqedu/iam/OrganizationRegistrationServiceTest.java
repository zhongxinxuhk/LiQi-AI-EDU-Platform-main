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
    }
}
