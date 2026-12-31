package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.OrganizationSnapshot;
import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 接收控制台全量组织快照 [TD-7.4.2]。
 *
 * <p>直接覆盖 IAM 的运行期视图，但保留已有组织/身份源的 IAM UUID，避免后续
 * external_identity 引用失效。密钥使用 IAM 自己的 SM4 密钥重新加密后落库。</p>
 */
@Service
public class OrganizationSnapshotService {

    public record SyncResult(int organizationCount, int domainCount, int idpCount, Instant syncedAt) {
    }

    private static final Set<String> STATUSES = Set.of("ACTIVE", "DISABLED", "PENDING");
    private static final Set<String> IDP_TYPES = Set.of(
            "FEISHU", "WECOM", "TODAY_CAMPUS", "CHAOXING", "CAS", "OAUTH2", "OIDC", "SAML", "LDAP",
            "GITHUB", "GITEE", "DOUYIN", "ALIPAY", "MODELSCOPE");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final IamSecretCodec secrets;

    public OrganizationSnapshotService(JdbcTemplate jdbc, IamSecretCodec secrets) {
        this.jdbc = jdbc;
        this.secrets = secrets;
    }

    @Transactional
    public SyncResult replace(OrganizationSnapshot snapshot) {
        List<OrganizationSnapshot.Organization> organizations = snapshot == null
                || snapshot.organizations() == null ? List.of() : snapshot.organizations();
        validate(organizations);

        int domainCount = 0;
        int idpCount = 0;
        for (OrganizationSnapshot.Organization organization : organizations) {
            UUID organizationId = upsertOrganization(organization);
            replaceDomains(organizationId, organization.domains());
            replaceIdps(organizationId, organization.idps());
            domainCount += organization.domains() == null ? 0 : organization.domains().size();
            idpCount += organization.idps() == null ? 0 : organization.idps().size();
        }
        saveSyncTime();
        return new SyncResult(organizations.size(), domainCount, idpCount, Instant.now());
    }

    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT o.id, o.channel_id, o.code, o.name, o.short_name,
                       o.unified_social_credit_code, o.status, o.created_at, o.updated_at,
                       (SELECT COUNT(*) FROM iam_organization_domain d
                         WHERE d.organization_id = o.id) AS domain_count,
                       (SELECT COUNT(*) FROM iam_org_idp i
                         WHERE i.organization_id = o.id) AS idp_count
                  FROM iam_organization o
                 ORDER BY o.code
                """);
    }

    private UUID upsertOrganization(OrganizationSnapshot.Organization organization) {
        String channelId = requireText(organization.id(), "组织 id 不能为空");
        String code = requireText(organization.code(), "组织 code 不能为空");
        String name = requireText(organization.name(), "组织名称不能为空");
        String status = organization.status() == null || organization.status().isBlank()
                ? "ACTIVE" : organization.status().strip().toUpperCase(Locale.ROOT);
        if (!STATUSES.contains(status)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "组织状态不合法");
        }
        String shortName = clean(organization.shortName());
        String uscc = clean(organization.unifiedSocialCreditCode());

        List<Map<String, Object>> existing = jdbc.queryForList(
                "SELECT id, code FROM iam_organization WHERE channel_id = ?", channelId);
        ensureUnique("SELECT channel_id FROM iam_organization WHERE code = ?", code, channelId,
                "组织 code 已被其它组织使用");
        if (uscc != null) {
            ensureUnique("SELECT channel_id FROM iam_organization WHERE unified_social_credit_code = ?",
                    uscc, channelId, "统一社会信用代码已被其它组织使用");
        }

        if (existing.isEmpty()) {
            UUID id = UUID.randomUUID();
            jdbc.update("""
                    INSERT INTO iam_organization(
                        id, channel_id, code, name, short_name, unified_social_credit_code,
                        status, created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, NOW(), NOW())
                    """, id, channelId, code, name, shortName, uscc, status);
            return id;
        }

        UUID id = UUID.fromString(String.valueOf(existing.get(0).get("id")));
        jdbc.update("""
                UPDATE iam_organization
                   SET code = ?, name = ?, short_name = ?, unified_social_credit_code = ?,
                       status = ?, updated_at = NOW()
                 WHERE id = ?
                """, code, name, shortName, uscc, status, id);
        return id;
    }

    private void replaceDomains(UUID organizationId, List<OrganizationSnapshot.Domain> domains) {
        List<OrganizationSnapshot.Domain> safeDomains = domains == null ? List.of() : domains;
        jdbc.update("DELETE FROM iam_organization_domain WHERE organization_id = ?", organizationId);
        for (OrganizationSnapshot.Domain domain : safeDomains) {
            UUID id = uuid(domain.id(), "域名 id 不合法");
            String value = requireText(domain.domain(), "组织域名不能为空");
            ensureDomainAvailable(organizationId, id, value);
            jdbc.update("""
                    INSERT INTO iam_organization_domain(
                        id, organization_id, domain, is_primary, created_at)
                    VALUES (?, ?, ?, ?, NOW())
                    """, id, organizationId, value, domain.primary());
        }
    }

    private void replaceIdps(UUID organizationId, List<OrganizationSnapshot.IdentityProvider> idps) {
        List<OrganizationSnapshot.IdentityProvider> safeIdps = idps == null ? List.of() : idps;
        Set<String> channelIds = new HashSet<>();
        for (OrganizationSnapshot.IdentityProvider idp : safeIdps) {
            channelIds.add(requireText(idp.id(), "身份源 id 不能为空"));
        }

        jdbc.update("UPDATE iam_org_idp SET is_default = FALSE WHERE organization_id = ?", organizationId);
        for (OrganizationSnapshot.IdentityProvider idp : safeIdps) {
            String channelId = requireText(idp.id(), "身份源 id 不能为空");
            List<Map<String, Object>> existing = jdbc.queryForList(
                    "SELECT id, organization_id, secret_cipher FROM iam_org_idp WHERE channel_id = ?",
                    channelId);
            if (!existing.isEmpty() && !organizationId.toString()
                    .equals(String.valueOf(existing.get(0).get("organization_id")))) {
                throw new ApiException(HttpStatus.CONFLICT, "身份源 channel_id 已被其它组织使用");
            }
            String secretCipher = idp.secret() == null || idp.secret().isBlank()
                    ? existing.isEmpty() ? null : (String) existing.get(0).get("secret_cipher")
                    : secrets.encrypt(idp.secret());
            String configJson = configJson(idp.config());
            if (existing.isEmpty()) {
                jdbc.update("""
                        INSERT INTO iam_org_idp(
                            id, organization_id, channel_id, name, type, mode, endpoint, client_id,
                            secret_cipher, config_json, priority, is_default, enabled,
                            created_at, updated_at)
                        VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, CAST(? AS JSONB), ?, ?, ?, NOW(), NOW())
                        """, UUID.randomUUID(), organizationId, channelId,
                        requireText(idp.name(), "身份源名称不能为空"),
                        upper(idp.type()), upper(idp.mode()), clean(idp.endpoint()), clean(idp.clientId()),
                        secretCipher, configJson, idp.priority(), idp.isDefault(), idp.enabled());
            } else {
                UUID id = UUID.fromString(String.valueOf(existing.get(0).get("id")));
                jdbc.update("""
                        UPDATE iam_org_idp
                           SET organization_id = ?, name = ?, type = ?, mode = ?, endpoint = ?,
                               client_id = ?, secret_cipher = ?, config_json = CAST(? AS JSONB),
                               priority = ?, is_default = ?, enabled = ?, updated_at = NOW()
                         WHERE id = ?
                        """, organizationId, requireText(idp.name(), "身份源名称不能为空"),
                        upper(idp.type()), upper(idp.mode()), clean(idp.endpoint()), clean(idp.clientId()),
                        secretCipher, configJson, idp.priority(), idp.isDefault(), idp.enabled(), id);
            }
        }

        if (channelIds.isEmpty()) {
            jdbc.update("""
                    UPDATE iam_org_idp
                       SET enabled = FALSE, is_default = FALSE, updated_at = NOW()
                     WHERE organization_id = ?
                    """, organizationId);
        } else {
            List<Object> args = new ArrayList<>();
            args.add(organizationId);
            args.addAll(channelIds);
            jdbc.update("""
                    UPDATE iam_org_idp
                       SET enabled = FALSE, is_default = FALSE, updated_at = NOW()
                     WHERE organization_id = ?
                       AND channel_id NOT IN (""" + placeholders(channelIds.size()) + ")",
                    args.toArray());
        }
    }

    private void saveSyncTime() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM iam_org_sync WHERE id = 1", Integer.class);
        if (count != null && count > 0) {
            jdbc.update("UPDATE iam_org_sync SET synced_at = NOW() WHERE id = 1");
        } else {
            jdbc.update("INSERT INTO iam_org_sync(id, synced_at) VALUES (1, NOW())");
        }
    }

    private void validate(List<OrganizationSnapshot.Organization> organizations) {
        Set<String> channelIds = new HashSet<>();
        Set<String> codes = new HashSet<>();
        Set<String> domains = new HashSet<>();
        Set<String> domainIds = new HashSet<>();
        Set<String> idpIds = new HashSet<>();
        for (OrganizationSnapshot.Organization organization : organizations) {
            String channelId = requireText(organization.id(), "组织 id 不能为空");
            uuid(channelId, "组织 id 不合法");
            if (!channelIds.add(channelId)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "组织 id 重复：" + channelId);
            }
            String code = requireText(organization.code(), "组织 code 不能为空");
            if (!codes.add(code)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "组织 code 重复：" + code);
            }
            String status = organization.status() == null || organization.status().isBlank()
                    ? "ACTIVE" : organization.status().strip().toUpperCase(Locale.ROOT);
            if (!STATUSES.contains(status)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "组织状态不合法");
            }

            List<OrganizationSnapshot.Domain> organizationDomains = organization.domains() == null
                    ? List.of() : organization.domains();
            int primaryCount = 0;
            for (OrganizationSnapshot.Domain domain : organizationDomains) {
                String domainId = requireText(domain.id(), "域名 id 不能为空");
                uuid(domainId, "域名 id 不合法");
                if (!domainIds.add(domainId)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "域名 id 重复：" + domainId);
                }
                String value = requireText(domain.domain(), "组织域名不能为空");
                if (!domains.add(value)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "组织域名重复：" + value);
                }
                if (domain.primary()) {
                    primaryCount++;
                }
            }
            if (primaryCount > 1) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "同一组织只能有一个主域名");
            }

            List<OrganizationSnapshot.IdentityProvider> organizationIdps = organization.idps() == null
                    ? List.of() : organization.idps();
            Set<String> names = new HashSet<>();
            int defaultCount = 0;
            int enabledCount = 0;
            for (OrganizationSnapshot.IdentityProvider idp : organizationIdps) {
                String idpId = requireText(idp.id(), "身份源 id 不能为空");
                uuid(idpId, "身份源 id 不合法");
                if (!idpIds.add(idpId)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "身份源 id 重复：" + idpId);
                }
                String name = requireText(idp.name(), "身份源名称不能为空");
                if (!names.add(name)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "同一组织下身份源名称重复：" + name);
                }
                if (idp.priority() < 0) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "身份源优先级不能为负数");
                }
                String type = requireText(idp.type(), "身份源类型不能为空")
                        .toUpperCase(Locale.ROOT);
                if (!IDP_TYPES.contains(type)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "身份源类型不合法：" + type);
                }
                String mode = requireText(idp.mode(), "身份源模式不能为空")
                        .toUpperCase(Locale.ROOT);
                String expected = "LDAP".equals(type) ? "FORM" : "REDIRECT";
                if (!expected.equals(mode)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST,
                            "LDAP 只能使用 FORM，其它身份源只能使用 REDIRECT");
                }
                if (idp.enabled()) {
                    enabledCount++;
                    if (idp.isDefault()) {
                        defaultCount++;
                    }
                } else if (idp.isDefault()) {
                    throw new ApiException(HttpStatus.BAD_REQUEST, "默认身份源必须启用");
                }
            }
            if (enabledCount > 0 && defaultCount != 1) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "组织存在启用身份源时必须有且仅有一个默认身份源");
            }
        }
    }

    private void ensureDomainAvailable(UUID organizationId, UUID domainId, String domain) {
        List<Map<String, Object>> owners = jdbc.queryForList(
                "SELECT organization_id FROM iam_organization_domain WHERE domain = ?", domain);
        if (!owners.isEmpty() && !organizationId.toString()
                .equals(String.valueOf(owners.get(0).get("organization_id")))) {
            throw new ApiException(HttpStatus.CONFLICT, "组织域名已被其它组织使用");
        }
        List<Map<String, Object>> ids = jdbc.queryForList(
                "SELECT organization_id FROM iam_organization_domain WHERE id = ?", domainId);
        if (!ids.isEmpty() && !organizationId.toString()
                .equals(String.valueOf(ids.get(0).get("organization_id")))) {
            throw new ApiException(HttpStatus.CONFLICT, "域名 id 已被其它组织使用");
        }
    }

    private String configJson(Map<String, Object> config) {
        if (config == null) {
            return null;
        }
        try {
            return JSON.writeValueAsString(config);
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源协议参数无法序列化");
        }
    }

    private String upper(String value) {
        return value == null ? null : value.strip().toUpperCase(Locale.ROOT);
    }

    private void ensureUnique(String sql, String value, String currentChannelId, String message) {
        List<Map<String, Object>> rows = jdbc.queryForList(sql, value);
        if (rows.isEmpty()) {
            return;
        }
        String owner = rows.get(0).get("channel_id") == null
                ? null : String.valueOf(rows.get(0).get("channel_id"));
        if (!currentChannelId.equals(owner)) {
            throw new ApiException(HttpStatus.CONFLICT, message);
        }
    }

    private UUID uuid(String value, String message) {
        try {
            return UUID.fromString(value);
        } catch (RuntimeException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.strip();
    }

    private String clean(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private String placeholders(int count) {
        return String.join(",", java.util.Collections.nCopies(count, "?"));
    }
}