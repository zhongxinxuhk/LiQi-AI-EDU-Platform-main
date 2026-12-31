package cn.sec.hn.lqedu.console.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 第三方登录渠道目录。
 *
 * <p>控制台只维护渠道级默认信息（授权/令牌/用户信息地址、扫码入口、默认 scope），
 * 不保存任何组织应用 ID 或密钥。组织注册后通过 IAM 服务自行维护应用凭据。</p>
 */
@RestController
@RequestMapping("/api/v1/iam/login-channels")
public class IdpChannelController {

    public record ChannelRequest(
            String code,
            String name,
            String protocol,
            String authorizationUrl,
            String tokenUrl,
            String userinfoUrl,
            String qrLoginUrl,
            String scopes,
            String icon,
            String description,
            Integer sortOrder,
            Boolean enabled
    ) {
    }

    private static final List<String> PROTOCOLS =
            List.of("FEISHU", "OAUTH2", "OIDC", "CAS", "SAML", "LDAP");
    private static final Pattern CODE_PATTERN = Pattern.compile("[A-Z][A-Z0-9_]{1,31}");

    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public IdpChannelController(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, code, name, protocol, authorization_url, token_url, userinfo_url,
                       qr_login_url, scopes, icon, description, sort_order, enabled, builtin,
                       created_at, updated_at, version
                FROM sys_idp_channel
                ORDER BY sort_order, code
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody ChannelRequest request,
                                      HttpServletRequest httpRequest) {
        String code = normalizeCode(request.code());
        if (existsByCode(code, null)) {
            throw new ApiException(HttpStatus.CONFLICT, "渠道编码已存在");
        }
        ChannelRequest normalized = normalize(request, code, null);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_idp_channel(id, code, name, protocol, authorization_url,
                                            token_url, userinfo_url, qr_login_url, scopes,
                                            icon, description, sort_order, enabled, builtin,
                                            created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0,
                        datetime('now'), datetime('now'), 0)
                """, id, code, normalized.name(), normalized.protocol(),
                normalized.authorizationUrl(), normalized.tokenUrl(), normalized.userinfoUrl(),
                normalized.qrLoginUrl(), normalized.scopes(), normalized.icon(),
                normalized.description(), normalized.sortOrder(),
                normalized.enabled() ? 1 : 0);
        Map<String, Object> saved = get(id);
        audit.record(httpRequest, "IDP_CHANNEL_CREATE", "IDP_CHANNEL", id, null, saved);
        return saved;
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id,
                                      @RequestBody ChannelRequest request,
                                      HttpServletRequest httpRequest) {
        Map<String, Object> before = get(id);
        if (Integer.valueOf(1).equals(before.get("builtin")) && request.code() != null
                && !request.code().isBlank()
                && !String.valueOf(before.get("code")).equals(normalizeCode(request.code()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "内置渠道编码不可修改");
        }
        String code = String.valueOf(before.get("code"));
        ChannelRequest normalized = normalize(request, code, before);
        jdbc.update("""
                UPDATE sys_idp_channel
                SET name = ?, protocol = ?, authorization_url = ?, token_url = ?,
                    userinfo_url = ?, qr_login_url = ?, scopes = ?, icon = ?, description = ?,
                    sort_order = ?, enabled = ?, updated_at = datetime('now'),
                    version = version + 1
                WHERE id = ?
                """, normalized.name(), normalized.protocol(), normalized.authorizationUrl(),
                normalized.tokenUrl(), normalized.userinfoUrl(), normalized.qrLoginUrl(),
                normalized.scopes(), normalized.icon(), normalized.description(),
                normalized.sortOrder(), normalized.enabled() ? 1 : 0, id);
        Map<String, Object> after = get(id);
        audit.record(httpRequest, "IDP_CHANNEL_UPDATE", "IDP_CHANNEL", id, before, after);
        return after;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, HttpServletRequest httpRequest) {
        Map<String, Object> before = get(id);
        if (Integer.valueOf(1).equals(before.get("builtin"))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "内置渠道不可删除，可停用后保留给历史组织");
        }
        jdbc.update("DELETE FROM sys_idp_channel WHERE id = ?", id);
        audit.record(httpRequest, "IDP_CHANNEL_DELETE", "IDP_CHANNEL", id, before, null);
    }

    private Map<String, Object> get(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, code, name, protocol, authorization_url, token_url, userinfo_url,
                       qr_login_url, scopes, icon, description, sort_order, enabled, builtin,
                       created_at, updated_at, version
                FROM sys_idp_channel WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "登录渠道不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private boolean existsByCode(String code, String excludedId) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_idp_channel
                WHERE code = ? AND (? IS NULL OR id <> ?)
                """, Integer.class, code, excludedId, excludedId);
        return count != null && count > 0;
    }

    private ChannelRequest normalize(ChannelRequest request, String code, Map<String, Object> existing) {
        String name = text(request.name());
        if (name == null && existing != null) {
            name = String.valueOf(existing.get("name"));
        }
        if (name == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "渠道名称不能为空");
        }
        String protocol = request.protocol() == null ? null : request.protocol().strip().toUpperCase(Locale.ROOT);
        if (protocol == null && existing != null) {
            protocol = String.valueOf(existing.get("protocol"));
        }
        if (protocol == null || !PROTOCOLS.contains(protocol)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "渠道协议不合法");
        }
        boolean isLdap = "LDAP".equals(protocol);
        String authorizationUrl = mergeUrl(request.authorizationUrl(), existing, "authorization_url", isLdap);
        if (authorizationUrl == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, isLdap ? "LDAP 服务地址不能为空" : "授权地址不能为空");
        }
        String tokenUrl = mergeUrl(request.tokenUrl(), existing, "token_url", false);
        String userinfoUrl = mergeUrl(request.userinfoUrl(), existing, "userinfo_url", false);
        String qrLoginUrl = mergeUrl(request.qrLoginUrl(), existing, "qr_login_url", false);
        String scopes = mergeText(request.scopes(), existing, "scopes");
        String icon = mergeText(request.icon(), existing, "icon");
        String description = mergeText(request.description(), existing, "description");
        int sortOrder = request.sortOrder() == null && existing != null
                ? ((Number) existing.get("sort_order")).intValue()
                : (request.sortOrder() == null ? 100 : request.sortOrder());
        if (sortOrder < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "排序值不能为负数");
        }
        boolean enabled = request.enabled() == null && existing != null
                ? ((Number) existing.get("enabled")).intValue() == 1
                : request.enabled() == null || request.enabled();
        return new ChannelRequest(code, name, protocol, authorizationUrl, tokenUrl,
                userinfoUrl, qrLoginUrl, scopes, icon, description, sortOrder, enabled);
    }

    private String normalizeCode(String value) {
        String code = value == null ? "" : value.strip().toUpperCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(code).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "渠道编码需以大写字母开头，仅包含大写字母、数字和下划线");
        }
        return code;
    }

    private String mergeUrl(String value, Map<String, Object> existing, String column, boolean allowLdap) {
        String url = mergeText(value, existing, column);
        if (url == null) {
            return null;
        }
        String lower = url.toLowerCase(Locale.ROOT);
        boolean validHttp = lower.startsWith("https://") || lower.startsWith("http://");
        boolean validLdap = allowLdap && (lower.startsWith("ldap://") || lower.startsWith("ldaps://"));
        if (!validHttp && !validLdap) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    allowLdap ? "LDAP 渠道地址必须是 ldap(s):// 或 http(s):// URL"
                            : "渠道地址必须是 http(s) URL");
        }
        if (url.length() > 2048) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "渠道地址过长");
        }
        return url;
    }

    private String mergeText(String value, Map<String, Object> existing, String column) {
        if (value == null && existing != null) {
            return text(existing.get(column));
        }
        return text(value);
    }

    private String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).strip();
        return text.isEmpty() ? null : text;
    }
}
