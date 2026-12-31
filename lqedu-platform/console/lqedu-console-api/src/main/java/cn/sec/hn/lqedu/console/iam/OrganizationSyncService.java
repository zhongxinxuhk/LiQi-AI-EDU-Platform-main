package cn.sec.hn.lqedu.console.iam;

import cn.sec.hn.lqedu.common.dto.OrganizationSnapshot;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import cn.sec.hn.lqedu.console.service.ServiceCredentialResolver;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * 把控制台组织、域名、身份源快照推送到 IAM [TD-7.4.2]。
 *
 * <p>IAM 管理接口使用 Basic 认证；推送失败不回滚控制台配置，只把身份源标记为
 * {@code FAILED}，保留上一次成功同步时间，管理员再次调用同一接口即可重试。</p>
 */
@Service
public class OrganizationSyncService {

    private static final Logger log = LoggerFactory.getLogger(OrganizationSyncService.class);
    private static final int MAX_NOTE = 480;
    private static final ObjectMapper JSON = new ObjectMapper();

    public record SyncResult(boolean synced, int organizationCount, int domainCount,
                             int idpCount, String message, String syncedAt) {
    }

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final ServiceCredentialResolver credentials;
    private final RestClient restClient;
    private final String adminUrl;
    private final String username;
    private final String password;

    public OrganizationSyncService(
            JdbcTemplate jdbc,
            SecretCodec secrets,
            ServiceCredentialResolver credentials,
            @Value("${lqedu.iam.admin-url:http://127.0.0.1:8081}") String adminUrl,
            @Value("${lqedu.iam.admin-username:${LQEDU_IAM_ADMIN_USERNAME:admin}}") String username,
            @Value("${lqedu.iam.admin-password:${LQEDU_IAM_ADMIN_PASSWORD:admin}}") String password
    ) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.credentials = credentials;
        this.adminUrl = trimTrailingSlash(adminUrl);
        this.username = username;
        this.password = password;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(10));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public SyncResult syncAll() {
        try {
            OrganizationSnapshot snapshot = collectSnapshot();
            push(snapshot);
            String message = snapshot.organizations().isEmpty()
                    ? "已推送空组织快照"
                    : "已同步 " + snapshot.organizations().size() + " 个组织、"
                    + domainCount(snapshot) + " 个域名、" + idpCount(snapshot) + " 个身份源";
            mark("SYNCED", message);
            return new SyncResult(true, snapshot.organizations().size(),
                    domainCount(snapshot), idpCount(snapshot), message, Instant.now().toString());
        } catch (Exception exception) {
            String message = "同步 IAM 失败：" + rootMessage(exception);
            log.warn("Organization snapshot sync failed: {}", message, exception);
            mark("FAILED", message);
            return new SyncResult(false, 0, 0, 0, message, null);
        }
    }

    private OrganizationSnapshot collectSnapshot() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, code, name, short_name, unified_social_credit_code, status
                  FROM sys_organization
                 ORDER BY code
                """);
        List<OrganizationSnapshot.Organization> organizations = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String organizationId = text(row.get("id"));
            List<OrganizationSnapshot.Domain> domains = jdbc.queryForList("""
                    SELECT id, domain, is_primary
                      FROM sys_organization_domain
                     WHERE organization_id = ?
                     ORDER BY is_primary DESC, domain
                    """, organizationId).stream()
                    .map(domain -> new OrganizationSnapshot.Domain(
                            text(domain.get("id")),
                            text(domain.get("domain")),
                            number(domain.get("is_primary")) == 1))
                    .toList();
            List<OrganizationSnapshot.IdentityProvider> idps = jdbc.queryForList("""
                    SELECT id, name, type, mode, endpoint, client_id, secret_cipher,
                           config_json, priority, is_default, enabled
                      FROM sys_org_idp
                     WHERE organization_id = ?
                     ORDER BY enabled DESC, is_default DESC, priority, id
                    """, organizationId).stream()
                    .map(this::idpSnapshot)
                    .toList();
            organizations.add(new OrganizationSnapshot.Organization(
                    organizationId,
                    text(row.get("code")),
                    text(row.get("name")),
                    text(row.get("short_name")),
                    text(row.get("unified_social_credit_code")),
                    text(row.get("status")),
                    domains,
                    idps));
        }
        return new OrganizationSnapshot(organizations);
    }

    private OrganizationSnapshot.IdentityProvider idpSnapshot(Map<String, Object> row) {
        String name = text(row.get("name"));
        String secret;
        try {
            secret = secrets.decrypt(text(row.get("secret_cipher")));
        } catch (RuntimeException exception) {
            throw new IllegalStateException("身份源「" + name + "」密钥无法解密，请重新填写", exception);
        }
        return new OrganizationSnapshot.IdentityProvider(
                text(row.get("id")),
                name,
                text(row.get("type")),
                text(row.get("mode")),
                text(row.get("endpoint")),
                text(row.get("client_id")),
                secret,
                config(text(row.get("config_json"))),
                number(row.get("priority")),
                number(row.get("is_default")) == 1,
                number(row.get("enabled")) == 1);
    }

    private void push(OrganizationSnapshot snapshot) {
        ServiceCredentialResolver.Target target = credentials.resolve("iam", adminUrl, username, password);
        restClient.put()
                .uri(target.baseUrl() + "/api/admin/iam/organizations")
                .contentType(MediaType.APPLICATION_JSON)
                .headers(target::applyAuth)
                .body(snapshot)
                .retrieve()
                .toBodilessEntity();
    }

    private void mark(String state, String note) {
        String message = note == null || note.length() <= MAX_NOTE ? note : note.substring(0, MAX_NOTE);
        if ("SYNCED".equals(state)) {
            jdbc.update("""
                    UPDATE sys_org_idp
                       SET sync_state = 'SYNCED', sync_note = ?, synced_at = datetime('now')
                    """, message);
        } else {
            jdbc.update("""
                    UPDATE sys_org_idp
                       SET sync_state = 'FAILED', sync_note = ?
                    """, message);
        }
    }

    private Map<String, Object> config(String raw) {
        if (!hasText(raw)) {
            return Map.of();
        }
        try {
            return JSON.readValue(raw, new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception exception) {
            throw new IllegalStateException("身份源协议参数不是有效 JSON", exception);
        }
    }

    private int domainCount(OrganizationSnapshot snapshot) {
        return snapshot.organizations().stream().mapToInt(organization -> organization.domains().size()).sum();
    }

    private int idpCount(OrganizationSnapshot snapshot) {
        return snapshot.organizations().stream().mapToInt(organization -> organization.idps().size()).sum();
    }

    private static String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null || message.isBlank()
                ? current.getClass().getSimpleName()
                : message;
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static int number(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "http://127.0.0.1:8081";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}