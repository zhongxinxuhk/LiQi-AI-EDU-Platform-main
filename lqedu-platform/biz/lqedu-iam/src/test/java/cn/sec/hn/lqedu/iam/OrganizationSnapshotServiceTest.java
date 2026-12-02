package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.LqeduIamApplication;
import cn.sec.hn.lqedu.common.dto.OrganizationSnapshot;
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
 * IAM 组织快照接收契约 [TD-7.4.2]。使用 H2 PostgreSQL 模式，不依赖外部数据库。
 */
@SpringBootTest(classes = LqeduIamApplication.class, properties = {
        "spring.datasource.url=jdbc:h2:mem:iam-org;MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
        "spring.datasource.driver-class-name=org.h2.Driver",
        "spring.datasource.username=sa",
        "spring.datasource.password=",
        "spring.flyway.enabled=false",
        "spring.security.user.name=test-admin",
        "spring.security.user.password=test-password",
        "lqedu.cors.allowed-origins=http://localhost:3000",
        "lqedu.console.restore-on-startup=false"
})
class OrganizationSnapshotServiceTest {

    private static final String ORG_ID = "11111111-1111-1111-1111-111111111111";
    private static final String DOMAIN_ID = "22222222-2222-2222-2222-222222222222";
    private static final String IDP_ID = "33333333-3333-3333-3333-333333333333";

    @Autowired
    private OrganizationSnapshotService service;

    @Autowired
    private IamSecretCodec secretCodec;

    @Autowired
    private JdbcTemplate jdbc;

    @Test
    void replacesSnapshotAndKeepsSecretWhenNotResent() {
        OrganizationSnapshot first = snapshot("ACTIVE", "飞书主应用", "plain-secret", true);
        OrganizationSnapshotService.SyncResult result = service.replace(first);

        assertThat(result.organizationCount()).isEqualTo(1);
        assertThat(result.domainCount()).isEqualTo(1);
        assertThat(result.idpCount()).isEqualTo(1);

        String cipher = jdbc.queryForObject(
                "SELECT secret_cipher FROM iam_org_idp WHERE channel_id = ?", String.class, IDP_ID);
        assertThat(cipher).isNotEqualTo("plain-secret");
        assertThat(secretCodec.decrypt(cipher)).isEqualTo("plain-secret");

        OrganizationSnapshot second = snapshot("DISABLED", "飞书主应用（更新）", null, true);
        service.replace(second);

        String preserved = jdbc.queryForObject(
                "SELECT secret_cipher FROM iam_org_idp WHERE channel_id = ?", String.class, IDP_ID);
        assertThat(preserved).isEqualTo(cipher);
        assertThat(jdbc.queryForObject(
                "SELECT status FROM iam_organization WHERE channel_id = ?", String.class, ORG_ID))
                .isEqualTo("DISABLED");
        assertThat(jdbc.queryForObject("SELECT COUNT(*) FROM iam_org_sync", Integer.class)).isEqualTo(1);
    }

    @Test
    void rejectsEnabledIdpWithoutDefault() {
        OrganizationSnapshot invalid = new OrganizationSnapshot(List.of(
                new OrganizationSnapshot.Organization(
                        "44444444-4444-4444-4444-444444444444", "org-2", "无效组织", null, null, "ACTIVE",
                        List.of(),
                        List.of(new OrganizationSnapshot.IdentityProvider(
                                "55555555-5555-5555-5555-555555555555", "OIDC", "OIDC",
                                "REDIRECT", "https://id.example", "client", null, Map.of(),
                                10, false, true)))));

        assertThatThrownBy(() -> service.replace(invalid))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("默认身份源");
    }

    private OrganizationSnapshot snapshot(String status, String idpName, String secret, boolean isDefault) {
        return new OrganizationSnapshot(List.of(
                new OrganizationSnapshot.Organization(
                        ORG_ID, "org-1", "测试组织", null, null, status,
                        List.of(new OrganizationSnapshot.Domain(DOMAIN_ID, "sync.example.edu", true)),
                        List.of(new OrganizationSnapshot.IdentityProvider(
                                IDP_ID, idpName, "FEISHU", "REDIRECT", "https://open.feishu.cn",
                                "cli_sync", secret, Map.of("tenantKey", "tenant-sync"),
                                10, isDefault, true)))));
    }
}