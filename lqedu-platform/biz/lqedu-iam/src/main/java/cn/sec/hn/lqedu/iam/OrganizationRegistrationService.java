package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.core.JsonProcessingException;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 组织机构注册与组织级身份源应用凭据维护。
 *
 * <p>控制台只提供渠道默认 URL；本服务让组织在注册后自行填写所选渠道的
 * client_id、client_secret、协议参数和回调配置。密钥使用 IAM 自己的 SM4 密钥重新加密，
 * 查询接口永远不返回明文或密文。</p>
 */
@Service
public class OrganizationRegistrationService {

    public record DomainRequest(String domain, Boolean primary) {
    }

    public record OrganizationRequest(
            String code,
            String name,
            String shortName,
            String unifiedSocialCreditCode,
            List<DomainRequest> domains
    ) {
    }

    public record IdpCredentialRequest(
            String name,
            String mode,
            String endpoint,
            String clientId,
            String secret,
            Map<String, Object> config,
            Integer priority,
            Boolean isDefault,
            Boolean enabled
    ) {
    }

    private static final Set<String> IDP_TYPES = Set.of(
            "FEISHU", "WECOM", "TODAY_CAMPUS", "CHAOXING", "CAS", "OAUTH2", "OIDC", "SAML", "LDAP",
            "GITHUB", "GITEE", "DOUYIN", "ALIPAY", "MODELSCOPE");
    private static final Set<String> MODES = Set.of("REDIRECT", "FORM");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final IamSecretCodec secrets;
    private final ChaoxingService chaoxingService;

    public OrganizationRegistrationService(JdbcTemplate jdbc, IamSecretCodec secrets,
                                           ChaoxingService chaoxingService) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.chaoxingService = chaoxingService;
    }

    public List<Map<String, Object>> listOrganizations() {
        return jdbc.queryForList("""
                SELECT id, channel_id, code, name, short_name, unified_social_credit_code,
                       status, created_at, updated_at
                  FROM iam_organization
                 ORDER BY code
                """);
    }

    @Transactional
    public Map<String, Object> register(OrganizationRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "组织注册信息不能为空");
        }
        String code = requireText(request.code(), "组织编码不能为空").toUpperCase(Locale.ROOT);
        String name = requireText(request.name(), "组织名称不能为空");
        String shortName = clean(request.shortName());
        String uscc = clean(request.unifiedSocialCreditCode());
        if (!jdbc.queryForList("SELECT id FROM iam_organization WHERE code = ?", code).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "组织编码已存在");
        }
        if (uscc != null && !jdbc.queryForList(
                "SELECT id FROM iam_organization WHERE unified_social_credit_code = ?", uscc).isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT, "统一社会信用代码已存在");
        }

        UUID organizationId = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO iam_organization(
                    id, channel_id, code, name, short_name, unified_social_credit_code,
                    status, created_at, updated_at)
                VALUES (?, NULL, ?, ?, ?, ?, 'ACTIVE', NOW(), NOW())
                """, organizationId, code, name, shortName, uscc);
        insertDomains(organizationId, request.domains());
        return organization(organizationId.toString());
    }

    public List<Map<String, Object>> listIdps(String organization) {
        UUID organizationId = requireOrganization(organization);
        return idpRows(jdbc.queryForList("""
                SELECT i.id, i.organization_id, i.channel_id, i.name, i.type, i.mode,
                       i.endpoint, i.client_id, i.priority, i.is_default, i.enabled,
                       i.config_json,
                       i.created_at, i.updated_at,
                       (i.secret_cipher IS NOT NULL) AS has_secret
                  FROM iam_org_idp i
                 WHERE i.organization_id = ?
                 ORDER BY i.enabled DESC, i.is_default DESC, i.priority, i.id
                """, organizationId));
    }

    @Transactional
    public Map<String, Object> upsertIdp(
            String organization,
            String type,
            IdpCredentialRequest request
    ) {
        UUID organizationId = requireOrganization(organization);
        String idpType = requireText(type, "身份源类型不能为空").toUpperCase(Locale.ROOT);
        if (!IDP_TYPES.contains(idpType)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不支持的身份源类型：" + idpType);
        }
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源配置不能为空");
        }
        String mode = request.mode() == null || request.mode().isBlank()
                ? ("LDAP".equals(idpType) ? "FORM" : "REDIRECT")
                : request.mode().strip().toUpperCase(Locale.ROOT);
        if (!MODES.contains(mode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源模式不合法");
        }
        String name = requireText(request.name(), idpType + " 登录");
        int priority = request.priority() == null ? 100 : request.priority();
        if (priority < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源优先级不能为负数");
        }
        boolean isDefault = Boolean.TRUE.equals(request.isDefault());
        boolean enabled = request.enabled() == null || request.enabled();

        Map<String, Object> existing = findExisting(organizationId, idpType, name);
        String configJson = json(prepareConfig(request.config(), existing));
        String secretCipher;
        if (existing == null) {
            secretCipher = secrets.encrypt(clean(request.secret()));
            if (isDefault) {
                clearDefault(organizationId);
            }
            jdbc.update("""
                    INSERT INTO iam_org_idp(
                        id, organization_id, channel_id, name, type, mode, endpoint, client_id,
                        secret_cipher, config_json, priority, is_default, enabled,
                        created_at, updated_at)
                    VALUES (?, ?, NULL, ?, ?, ?, ?, ?, ?, CAST(? AS JSONB), ?, ?, ?, NOW(), NOW())
                    """, UUID.randomUUID(), organizationId, name, idpType, mode,
                    clean(request.endpoint()), clean(request.clientId()), secretCipher,
                    configJson, priority, isDefault, enabled);
        } else {
            secretCipher = request.secret() == null || request.secret().isBlank()
                    ? (String) existing.get("secret_cipher")
                    : secrets.encrypt(request.secret());
            if (isDefault) {
                clearDefault(organizationId);
            }
            jdbc.update("""
                    UPDATE iam_org_idp
                       SET name = ?, type = ?, mode = ?, endpoint = ?, client_id = ?,
                           secret_cipher = ?, config_json = CAST(? AS JSONB), priority = ?,
                           is_default = ?, enabled = ?, updated_at = NOW()
                     WHERE id = ?
                    """, name, idpType, mode, clean(request.endpoint()), clean(request.clientId()),
                    secretCipher, configJson, priority, isDefault, enabled, existing.get("id"));
        }
        return idpView(organizationId, idpType);
    }

    @Transactional
    public Map<String, Object> fetchChaoxingAccessToken(String organization) {
        UUID organizationId = requireOrganization(organization);
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT o.code AS org_code, o.name AS org_name,
                       i.id, i.channel_id, i.name, i.type, i.mode, i.endpoint,
                       i.client_id, i.secret_cipher, i.config_json
                  FROM iam_org_idp i
                  JOIN iam_organization o ON o.id = i.organization_id
                 WHERE i.organization_id = ? AND i.type = 'CHAOXING'
                 ORDER BY i.priority, i.id
                 LIMIT 1
                """, organizationId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "该组织尚未配置学习通身份源，请先保存 APPID 与 APPKEY。");
        }
        Map<String, Object> row = rows.get(0);
        Map<String, Object> rawConfig = parseConfigMap(row.get("config_json"));
        IdpContext ctx = new IdpContext(
                organizationId,
                String.valueOf(row.get("org_code")),
                String.valueOf(row.get("org_name")),
                (UUID) row.get("id"),
                row.get("channel_id") == null ? null : String.valueOf(row.get("channel_id")),
                String.valueOf(row.get("name")),
                "CHAOXING",
                String.valueOf(row.get("mode")),
                row.get("endpoint") == null ? null : String.valueOf(row.get("endpoint")),
                row.get("client_id") == null ? null : String.valueOf(row.get("client_id")),
                secrets.decrypt(row.get("secret_cipher") == null ? null : String.valueOf(row.get("secret_cipher"))),
                rawConfig
        );

        ChaoxingService.BasicAccessToken token = chaoxingService.fetchBasicAccessToken(ctx);
        Map<String, Object> updatedConfig = new LinkedHashMap<>(rawConfig);
        updatedConfig.remove("accessToken");
        updatedConfig.put("accessTokenCipher", secrets.encrypt(token.accessToken()));
        if (token.expireTime() != null) {
            updatedConfig.put("accessTokenExpireTime", token.expireTime());
        }
        jdbc.update("""
                UPDATE iam_org_idp
                   SET config_json = CAST(? AS JSONB), updated_at = NOW()
                 WHERE id = ?
                """, json(updatedConfig), row.get("id"));

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("ok", true);
        out.put("hasAccessToken", true);
        out.put("expireTime", token.expireTime());
        out.put("message", "已通过学习通开放平台获取并加密保存基础 AccessToken。");
        return out;
    }

    private void insertDomains(UUID organizationId, List<DomainRequest> domains) {
        if (domains == null || domains.isEmpty()) {
            return;
        }
        long primaryCount = domains.stream().filter(d -> Boolean.TRUE.equals(d.primary())).count();
        if (primaryCount > 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "同一组织只能有一个主域名");
        }
        for (DomainRequest domain : domains) {
            String value = requireText(domain == null ? null : domain.domain(), "组织域名不能为空");
            if (!jdbc.queryForList("SELECT id FROM iam_organization_domain WHERE domain = ?", value).isEmpty()) {
                throw new ApiException(HttpStatus.CONFLICT, "组织域名已被使用：" + value);
            }
            jdbc.update("""
                    INSERT INTO iam_organization_domain(
                        id, organization_id, domain, is_primary, created_at)
                    VALUES (?, ?, ?, ?, NOW())
                    """, UUID.randomUUID(), organizationId, value, Boolean.TRUE.equals(domain.primary()));
        }
    }

    private UUID requireOrganization(String organization) {
        String value = requireText(organization, "组织标识不能为空");
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id FROM iam_organization
                 WHERE CAST(id AS VARCHAR) = ? OR code = ?
                """, value, value);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "组织不存在");
        }
        return UUID.fromString(String.valueOf(rows.get(0).get("id")));
    }

    private Map<String, Object> organization(String organizationId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, channel_id, code, name, short_name, unified_social_credit_code,
                       status, created_at, updated_at
                  FROM iam_organization WHERE id = ?
                """, UUID.fromString(organizationId));
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "组织不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private Map<String, Object> findExisting(UUID organizationId, String type, String name) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, type, secret_cipher, config_json
                  FROM iam_org_idp
                 WHERE organization_id = ? AND (type = ? OR name = ?)
                 ORDER BY CASE WHEN type = ? THEN 0 ELSE 1 END, priority, id
                 LIMIT 1
                """, organizationId, type, name, type);
        if (rows.isEmpty()) {
            return null;
        }
        Map<String, Object> row = rows.get(0);
        if (!type.equalsIgnoreCase(String.valueOf(row.get("type")))) {
            throw new ApiException(HttpStatus.CONFLICT, "身份源名称已被其它类型使用");
        }
        Map<String, Object> result = new LinkedHashMap<>(row);
        result.put("secret_cipher", row.get("secret_cipher"));
        result.put("config_json", row.get("config_json"));
        return result;
    }

    private Map<String, Object> idpView(UUID organizationId, String type) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT i.id, i.organization_id, i.channel_id, i.name, i.type, i.mode,
                       i.endpoint, i.client_id, i.priority, i.is_default, i.enabled,
                       i.config_json,
                       i.created_at, i.updated_at,
                       (i.secret_cipher IS NOT NULL) AS has_secret
                  FROM iam_org_idp i
                 WHERE i.organization_id = ? AND i.type = ?
                 ORDER BY i.priority, i.id
                 LIMIT 1
                """, organizationId, type);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "身份源不存在");
        }
        return idpRows(rows).get(0);
    }

    private List<Map<String, Object>> idpRows(List<Map<String, Object>> rows) {
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> item = new LinkedHashMap<>(row);
            Map<String, Object> parsed = parseConfigMap(item.get("config_json"));
            Map<String, Object> sanitized = new LinkedHashMap<>(parsed);
            boolean hasAccessToken = sanitized.remove("accessTokenCipher") != null
                    || sanitized.remove("accessToken") != null;
            if (hasAccessToken) {
                sanitized.put("hasAccessToken", true);
            }
            item.put("config_json", sanitized);
            result.add(item);
        }
        return result;
    }

    private Map<String, Object> prepareConfig(Map<String, Object> incoming, Map<String, Object> existing) {
        Map<String, Object> existingMap = existing == null ? Map.of() : parseConfigMap(existing.get("config_json"));
        Map<String, Object> next = new LinkedHashMap<>();
        if (incoming != null) {
            next.putAll(incoming);
        }
        Object rawToken = next.remove("accessToken");
        String plainToken = rawToken == null ? null : clean(String.valueOf(rawToken));
        if (plainToken != null) {
            next.put("accessTokenCipher", secrets.encrypt(plainToken));
        } else if (existingMap.containsKey("accessTokenCipher")) {
            next.put("accessTokenCipher", existingMap.get("accessTokenCipher"));
            if (!next.containsKey("accessTokenExpireTime") && existingMap.containsKey("accessTokenExpireTime")) {
                next.put("accessTokenExpireTime", existingMap.get("accessTokenExpireTime"));
            }
        }
        next.remove("hasAccessToken");
        return next;
    }

    private Map<String, Object> parseConfigMap(Object rawConfig) {
        if (rawConfig == null || String.valueOf(rawConfig).isBlank()) {
            return Map.of();
        }
        try {
            String text = configText(rawConfig);
            Object parsed = JSON.readValue(text, Object.class);
            if (parsed instanceof String nested) {
                parsed = JSON.readValue(nested, Object.class);
            }
            if (parsed instanceof Map<?, ?> map) {
                Map<String, Object> copy = new LinkedHashMap<>();
                for (Map.Entry<?, ?> entry : map.entrySet()) {
                    copy.put(String.valueOf(entry.getKey()), entry.getValue());
                }
                return copy;
            }
            return Map.of();
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "身份源协议参数损坏");
        }
    }

    private String configText(Object raw) throws Exception {
        if (raw instanceof byte[] bytes) {
            return new String(bytes, java.nio.charset.StandardCharsets.UTF_8);
        }
        if (raw instanceof String text) {
            return text;
        }
        if ("org.postgresql.util.PGobject".equals(raw.getClass().getName())) {
            return String.valueOf(raw.getClass().getMethod("getValue").invoke(raw));
        }
        return String.valueOf(raw);
    }

    private void clearDefault(UUID organizationId) {
        jdbc.update("UPDATE iam_org_idp SET is_default = FALSE, updated_at = NOW() "
                + "WHERE organization_id = ?", organizationId);
    }

    private String json(Map<String, Object> config) {
        try {
            return JSON.writeValueAsString(config == null ? Map.of() : config);
        } catch (JsonProcessingException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源协议参数不是有效 JSON");
        }
    }

    private static String requireText(String value, String message) {
        String text = clean(value);
        if (text == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return text;
    }

    private static String clean(String value) {
        if (value == null) {
            return null;
        }
        String text = value.strip();
        return text.isEmpty() ? null : text;
    }
}
