package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.LqeduIamApplication;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.jdbc.core.JdbcTemplate;

import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * IAM 组织/身份源运行期解析与登录页公开视图 [TD-7.4.3 / TD-7.4.6]。
 */
@SpringBootTest(classes = LqeduIamApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:iam-auth;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.security.user.name=test-admin",
        "spring.security.user.password=test-password",
        "lqedu.cors.allowed-origins=http://localhost:3000",
        "lqedu.console.restore-on-startup=false"
})
class OrganizationAuthResolverTest {

    private static final UUID ORGANIZATION_ID = UUID.fromString("aaaaaaaa-aaaa-aaaa-aaaa-aaaaaaaaaaaa");
    private static final UUID IDP_ID = UUID.fromString("bbbbbbbb-bbbb-bbbb-bbbb-bbbbbbbbbbbb");

    @Autowired
    private JdbcTemplate jdbc;

    @Autowired
    private IdpResolver idpResolver;

    @Autowired
    private OrganizationAuthService authService;

    @Test
    void resolvesByOrgCodeAndIdpIdAndHidesSecret() {
        jdbc.update("""
                INSERT INTO iam_organization(id, channel_id, code, name, short_name, status)
                VALUES (?, 'console-org', 'hnu', '湖南大学', '湖大', 'ACTIVE')
                """, ORGANIZATION_ID);
        jdbc.update("""
                INSERT INTO iam_organization_domain(id, organization_id, domain, is_primary)
                VALUES (?, ?, 'hnu.edu.cn', TRUE)
                """, UUID.randomUUID(), ORGANIZATION_ID);
        jdbc.update("""
                INSERT INTO iam_org_idp(
                    id, organization_id, channel_id, name, type, mode, client_id,
                    config_json, priority, is_default, enabled
                ) VALUES (?, ?, 'console-idp', '飞书主应用', 'FEISHU', 'REDIRECT', 'cli_hnu',
                          CAST('{"tenantKey":"tenant-hnu"}' AS JSONB), 10, TRUE, TRUE)
                """, IDP_ID, ORGANIZATION_ID);

        IdpContext byIamId = idpResolver.requireActive("hnu", IDP_ID.toString());
        assertThat(byIamId.organizationCode()).isEqualTo("hnu");
        assertThat(byIamId.idpName()).isEqualTo("飞书主应用");
        assertThat(byIamId.configText("tenantKey")).isEqualTo("tenant-hnu");

        IdpContext byChannelId = idpResolver.requireActive("hnu", "console-idp");
        assertThat(byChannelId.idpId()).isEqualTo(IDP_ID);
        assertThat(idpResolver.requireByAppId("cli_hnu").idpId()).isEqualTo(IDP_ID);

        OrganizationAuthView view = authService.resolveByEmail("student@hnu.edu.cn").orElseThrow();
        assertThat(view.code()).isEqualTo("hnu");
        assertThat(view.idps()).hasSize(1);
        assertThat(view.idps().get(0).id()).isEqualTo(IDP_ID);
        assertThat(authService.listOrganizations()).hasSize(1);
    }
}