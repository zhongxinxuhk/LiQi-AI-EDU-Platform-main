package cn.sec.hn.lqedu.console.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.transaction.annotation.Transactional;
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
import java.util.Set;
import java.util.UUID;
import java.util.regex.Pattern;

/**
 * 组织、组织域名与组织身份源的配置面 CRUD。
 *
 * <p>控制台只保存配置，不保存业务账号；身份源密钥用 {@link SecretCodec} 加密。
 * 组织 DELETE 是软停用，避免因 IAM 侧仍有账号引用而误删配置。</p>
 */
@RestController
@RequestMapping("/api/v1/organizations")
public class OrganizationController {

    public record OrganizationRequest(String code, String name, String shortName,
                                      String unifiedSocialCreditCode, String status) {
    }

    public record DomainRequest(String domain, Boolean primary) {
    }

    public record IdpRequest(String name, String type, String mode, String endpoint,
                             String clientId, String secret, Map<String, Object> config,
                             Integer priority, Boolean isDefault, Boolean enabled) {
    }

    private static final List<String> IDP_TYPES = List.of(
            "FEISHU", "WECOM", "TODAY_CAMPUS", "CAS", "OAUTH2", "OIDC", "SAML", "LDAP");
    private static final List<String> ORG_STATUSES = List.of("ACTIVE", "DISABLED", "PENDING");
    private static final Pattern CODE_PATTERN = Pattern.compile("[a-z0-9][a-z0-9_-]{0,63}");
    private static final Pattern DOMAIN_PATTERN = Pattern.compile(
            "[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?(\\.[a-z0-9]([a-z0-9-]{0,61}[a-z0-9])?)+");
    private static final Set<String> SENSITIVE_CONFIG_KEYS = Set.of(
            "secret", "client_secret", "clientsecret", "password", "passwd",
            "private_key", "privatekey", "access_token", "accesstoken",
            "refresh_token", "refreshtoken", "id_token", "idtoken", "credential");
    private static final ObjectMapper JSON = new ObjectMapper();

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final AuditService audit;
    private final OrganizationSyncService organizationSync;

    public OrganizationController(JdbcTemplate jdbc, SecretCodec secrets, AuditService audit,
                                  OrganizationSyncService organizationSync) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.audit = audit;
        this.organizationSync = organizationSync;
    }

    // ---------------------------------------------------------------- organizations

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT o.id, o.code, o.name, o.short_name, o.unified_social_credit_code,
                       o.status, o.created_at, o.updated_at, o.version,
                       (SELECT COUNT(*) FROM sys_organization_domain d
                         WHERE d.organization_id = o.id) AS domain_count,
                       (SELECT COUNT(*) FROM sys_org_idp i
                         WHERE i.organization_id = o.id) AS idp_count,
                       (SELECT COUNT(*) FROM sys_org_idp i
                         WHERE i.organization_id = o.id AND i.enabled = 1) AS enabled_idp_count
                FROM sys_organization o
                ORDER BY CASE WHEN o.status = 'ACTIVE' THEN 0 ELSE 1 END, o.name, o.code
                """);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable String id) {
        return organizationView(id);
    }

    @PostMapping("/sync")
    public Map<String, Object> sync(HttpServletRequest http) {
        OrganizationSyncService.SyncResult result = organizationSync.syncAll();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("synced", result.synced());
        response.put("organization_count", result.organizationCount());
        response.put("domain_count", result.domainCount());
        response.put("idp_count", result.idpCount());
        response.put("message", result.message());
        response.put("synced_at", result.syncedAt());
        audit.record(http, "ORGANIZATION_SYNC", "ORGANIZATION", "all", null, response);
        return response;
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@RequestBody OrganizationRequest request,
                                      HttpServletRequest http) {
        String code = normalizeCode(request.code());
        String name = requiredText(request.name(), "组织名称不能为空", 200);
        String shortName = optionalText(request.shortName(), 120, "组织简称过长");
        String uscc = normalizeUscc(request.unifiedSocialCreditCode());
        String status = normalizeStatus(request.status(), "ACTIVE");
        ensureCodeAvailable(code, null);
        ensureUsccAvailable(uscc, null);

        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_organization(id, code, name, short_name,
                                             unified_social_credit_code, status,
                                             created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, datetime('now'), datetime('now'), 0)
                """, id, code, name, shortName, uscc, status);
        Map<String, Object> saved = organizationView(id);
        audit.record(http, "ORGANIZATION_CREATE", "ORGANIZATION", id, null, saved);
        return saved;
    }

    @PutMapping("/{id}")
    @Transactional
    public Map<String, Object> update(@PathVariable String id,
                                      @RequestBody OrganizationRequest request,
                                      HttpServletRequest http) {
        Map<String, Object> before = organizationView(id);
        Map<String, Object> existing = requireOrganization(id);
        String code = request.code() == null
                ? String.valueOf(existing.get("code")) : normalizeCode(request.code());
        String name = request.name() == null
                ? String.valueOf(existing.get("name"))
                : requiredText(request.name(), "组织名称不能为空", 200);
        String shortName = request.shortName() == null
                ? (String) existing.get("short_name")
                : optionalText(request.shortName(), 120, "组织简称过长");
        String uscc = request.unifiedSocialCreditCode() == null
                ? (String) existing.get("unified_social_credit_code")
                : normalizeUscc(request.unifiedSocialCreditCode());
        String status = request.status() == null
                ? String.valueOf(existing.get("status")) : normalizeStatus(request.status(), "ACTIVE");
        ensureCodeAvailable(code, id);
        ensureUsccAvailable(uscc, id);

        jdbc.update("""
                UPDATE sys_organization
                   SET code = ?, name = ?, short_name = ?, unified_social_credit_code = ?,
                       status = ?, updated_at = datetime('now'), version = version + 1
                 WHERE id = ?
                """, code, name, shortName, uscc, status, id);
        Map<String, Object> after = organizationView(id);
        audit.record(http, "ORGANIZATION_UPDATE", "ORGANIZATION", id, before, after);
        return after;
    }

    /**
     * 软停用组织。控制台不掌握 IAM 账号引用，不能安全地物理删除；
     * 组织、域名和身份源保留，运行期由 IAM 按 status 拒绝登录。
     */
    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable String id, HttpServletRequest http) {
        Map<String, Object> before = organizationView(id);
        jdbc.update("""
                UPDATE sys_organization
                   SET status = 'DISABLED', updated_at = datetime('now'), version = version + 1
                 WHERE id = ?
                """, id);
        audit.record(http, "ORGANIZATION_DELETE", "ORGANIZATION", id, before, null);
    }

    // ---------------------------------------------------------------- domains

    @GetMapping("/{id}/domains")
    public List<Map<String, Object>> listDomains(@PathVariable String id) {
        requireOrganization(id);
        return domainViews(id);
    }

    @PostMapping("/{id}/domains")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createDomain(@PathVariable String id,
                                             @RequestBody DomainRequest request,
                                             HttpServletRequest http) {
        requireOrganization(id);
        String domain = normalizeDomain(request.domain());
        ensureDomainAvailable(domain, null);
        long count = countDomains(id);
        boolean primary = Boolean.TRUE.equals(request.primary()) || count == 0 || !hasPrimaryDomain(id);
        if (primary) {
            clearPrimaryDomain(id, null);
        }
        String domainId = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_organization_domain(id, organization_id, domain, is_primary, created_at)
                VALUES (?, ?, ?, ?, datetime('now'))
                """, domainId, id, domain, primary ? 1 : 0);
        Map<String, Object> saved = domainView(id, domainId);
        audit.record(http, "ORGANIZATION_DOMAIN_CREATE", "ORGANIZATION_DOMAIN", domainId,
                null, saved);
        return saved;
    }

    @PutMapping("/{id}/domains/{domainId}")
    @Transactional
    public Map<String, Object> updateDomain(@PathVariable String id,
                                             @PathVariable String domainId,
                                             @RequestBody DomainRequest request,
                                             HttpServletRequest http) {
        Map<String, Object> before = domainView(id, domainId);
        Map<String, Object> existing = requireDomain(id, domainId);
        String domain = request.domain() == null
                ? String.valueOf(existing.get("domain")) : normalizeDomain(request.domain());
        boolean oldPrimary = number(existing.get("is_primary")) == 1;
        boolean primary = request.primary() == null ? oldPrimary : request.primary();
        ensureDomainAvailable(domain, domainId);
        if (primary) {
            clearPrimaryDomain(id, domainId);
        }
        jdbc.update("""
                UPDATE sys_organization_domain
                   SET domain = ?, is_primary = ?
                 WHERE id = ? AND organization_id = ?
                """, domain, primary ? 1 : 0, domainId, id);
        Map<String, Object> after = domainView(id, domainId);
        audit.record(http, "ORGANIZATION_DOMAIN_UPDATE", "ORGANIZATION_DOMAIN", domainId,
                before, after);
        return after;
    }

    @DeleteMapping("/{id}/domains/{domainId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteDomain(@PathVariable String id, @PathVariable String domainId,
                             HttpServletRequest http) {
        Map<String, Object> before = domainView(id, domainId);
        jdbc.update("DELETE FROM sys_organization_domain WHERE id = ? AND organization_id = ?",
                domainId, id);
        promoteFirstDomain(id);
        audit.record(http, "ORGANIZATION_DOMAIN_DELETE", "ORGANIZATION_DOMAIN", domainId,
                before, null);
    }

    // ---------------------------------------------------------------- identity providers

    @GetMapping("/{id}/idps")
    public List<Map<String, Object>> listIdps(@PathVariable String id) {
        requireOrganization(id);
        return idpViews(id);
    }

    @GetMapping("/{id}/idps/{idpId}")
    public Map<String, Object> getIdp(@PathVariable String id, @PathVariable String idpId) {
        return idpView(id, idpId);
    }

    @PostMapping("/{id}/idps")
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> createIdp(@PathVariable String id,
                                          @RequestBody IdpRequest request,
                                          HttpServletRequest http) {
        requireOrganization(id);
        IdpValues values = idpValues(request, null);
        ensureIdpNameAvailable(id, values.name(), null);
        boolean hasDefault = hasDefaultIdp(id, null);
        boolean enabled = !Boolean.FALSE.equals(request.enabled());
        boolean requestedDefault = Boolean.TRUE.equals(request.isDefault());
        if (requestedDefault && !enabled) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "默认身份源必须启用");
        }
        boolean isDefault = enabled && (requestedDefault || !hasDefault);
        if (isDefault) {
            clearDefaultIdp(id, null);
        }

        String idpId = UUID.randomUUID().toString();
        String secretCipher = request.secret() == null || request.secret().isBlank()
                ? null : secrets.encrypt(request.secret());
        insertIdp(idpId, id, values, secretCipher, enabled, isDefault, "配置已保存");
        Map<String, Object> saved = idpView(id, idpId);
        audit.record(http, "ORG_IDP_CREATE", "ORG_IDP", idpId, null, saved);
        return saved;
    }

    @PutMapping("/{id}/idps/{idpId}")
    @Transactional
    public Map<String, Object> updateIdp(@PathVariable String id,
                                          @PathVariable String idpId,
                                          @RequestBody IdpRequest request,
                                          HttpServletRequest http) {
        Map<String, Object> before = idpView(id, idpId);
        Map<String, Object> existing = requireIdp(id, idpId);
        IdpValues values = idpValues(request, existing);
        ensureIdpNameAvailable(id, values.name(), idpId);

        boolean oldEnabled = number(existing.get("enabled")) == 1;
        boolean oldDefault = number(existing.get("is_default")) == 1;
        boolean enabled = request.enabled() == null ? oldEnabled : request.enabled();
        boolean requestedDefault = Boolean.TRUE.equals(request.isDefault());
        if (requestedDefault && !enabled) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "默认身份源必须启用");
        }

        long otherEnabled = countEnabledIdps(id, idpId);
        if (!enabled && oldDefault && otherEnabled > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "请先指定新的默认身份源，再停用当前默认身份源");
        }
        if (enabled && oldDefault && Boolean.FALSE.equals(request.isDefault())) {
            throw new ApiException(HttpStatus.CONFLICT, "请先指定新的默认身份源，再取消当前默认");
        }

        boolean isDefault;
        if (!enabled) {
            isDefault = false;
        } else if (requestedDefault || oldDefault) {
            isDefault = true;
        } else {
            isDefault = !hasDefaultIdp(id, idpId);
        }
        if (isDefault) {
            clearDefaultIdp(id, idpId);
        }

        String secretCipher = request.secret() == null || request.secret().isBlank()
                ? (String) existing.get("secret_cipher") : secrets.encrypt(request.secret());
        String configJson = values.configJson();
        jdbc.update("""
                UPDATE sys_org_idp
                   SET name = ?, type = ?, mode = ?, endpoint = ?, client_id = ?,
                       secret_cipher = ?, config_json = ?, priority = ?, is_default = ?,
                       enabled = ?, state = ?, sync_state = 'PENDING', sync_note = ?,
                       synced_at = NULL, last_note = ?, last_checked_at = datetime('now'),
                       updated_at = datetime('now'), version = version + 1
                 WHERE id = ? AND organization_id = ?
                """, values.name(), values.type(), values.mode(), values.endpoint(),
                values.clientId(), secretCipher, configJson, values.priority(),
                isDefault ? 1 : 0, enabled ? 1 : 0, state(values, enabled),
                request.secret() == null || request.secret().isBlank() ? "配置已更新" : "凭据已更新",
                request.secret() == null || request.secret().isBlank() ? "配置已更新" : "凭据已更新",
                idpId, id);
        Map<String, Object> after = idpView(id, idpId);
        audit.record(http, "ORG_IDP_UPDATE", "ORG_IDP", idpId, before, after);
        return after;
    }

    /**
     * 软停用身份源。若它是默认身份源且还有其它启用项，必须先指定新的默认。
     */
    @DeleteMapping("/{id}/idps/{idpId}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void deleteIdp(@PathVariable String id, @PathVariable String idpId,
                          HttpServletRequest http) {
        Map<String, Object> before = idpView(id, idpId);
        Map<String, Object> existing = requireIdp(id, idpId);
        boolean enabled = number(existing.get("enabled")) == 1;
        boolean isDefault = number(existing.get("is_default")) == 1;
        if (enabled && isDefault && countEnabledIdps(id, idpId) > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "请先指定新的默认身份源，再停用当前默认身份源");
        }
        jdbc.update("""
                UPDATE sys_org_idp
                   SET enabled = 0, is_default = 0, state = 'DISABLED',
                       sync_state = 'PENDING', sync_note = '已停用', synced_at = NULL,
                       updated_at = datetime('now'), version = version + 1
                 WHERE id = ? AND organization_id = ?
                """, idpId, id);
        audit.record(http, "ORG_IDP_DELETE", "ORG_IDP", idpId, before, null);
    }

    @PostMapping("/{id}/idps/{idpId}/default")
    @Transactional
    public Map<String, Object> setDefaultIdp(@PathVariable String id, @PathVariable String idpId,
                                              HttpServletRequest http) {
        Map<String, Object> before = idpView(id, idpId);
        Map<String, Object> existing = requireIdp(id, idpId);
        if (number(existing.get("enabled")) != 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "停用的身份源不能设为默认");
        }
        clearDefaultIdp(id, idpId);
        jdbc.update("""
                UPDATE sys_org_idp
                   SET is_default = 1, sync_state = 'PENDING', sync_note = '默认登录方式已更新',
                       synced_at = NULL, updated_at = datetime('now'), version = version + 1
                 WHERE id = ? AND organization_id = ?
                """, idpId, id);
        Map<String, Object> after = idpView(id, idpId);
        audit.record(http, "ORG_IDP_SET_DEFAULT", "ORG_IDP", idpId, before, after);
        return after;
    }

    // ---------------------------------------------------------------- views and lookups

    private Map<String, Object> organizationView(String id) {
        Map<String, Object> view = new LinkedHashMap<>(requireOrganization(id));
        view.put("domains", domainViews(id));
        view.put("idps", idpViews(id));
        return view;
    }

    private List<Map<String, Object>> domainViews(String organizationId) {
        return jdbc.queryForList("""
                SELECT id, organization_id, domain, is_primary, created_at
                FROM sys_organization_domain
                WHERE organization_id = ?
                ORDER BY is_primary DESC, domain
                """, organizationId);
    }

    private Map<String, Object> domainView(String organizationId, String domainId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, organization_id, domain, is_primary, created_at
                FROM sys_organization_domain
                WHERE id = ? AND organization_id = ?
                """, domainId, organizationId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "组织域名不存在");
        }
        return rows.get(0);
    }

    private List<Map<String, Object>> idpViews(String organizationId) {
        return jdbc.queryForList("""
                SELECT id, organization_id, name, type, mode, endpoint, client_id,
                       secret_cipher, config_json, priority, is_default, enabled,
                       state, sync_state, sync_note, synced_at, last_note,
                       last_checked_at, created_at, updated_at, version
                FROM sys_org_idp
                WHERE organization_id = ?
                ORDER BY enabled DESC, is_default DESC, priority, id
                """, organizationId).stream().map(this::idpView).toList();
    }

    private Map<String, Object> idpView(String organizationId, String idpId) {
        return idpView(requireIdp(organizationId, idpId));
    }

    private Map<String, Object> idpView(Map<String, Object> row) {
        Map<String, Object> view = new LinkedHashMap<>(row);
        Object cipher = view.remove("secret_cipher");
        view.put("has_secret", cipher != null);
        Object rawConfig = view.remove("config_json");
        view.put("config", parseConfig(rawConfig));
        return view;
    }

    private Map<String, Object> requireOrganization(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_organization WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "组织不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private Map<String, Object> requireDomain(String organizationId, String domainId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT * FROM sys_organization_domain
                WHERE id = ? AND organization_id = ?
                """, domainId, organizationId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "组织域名不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private Map<String, Object> requireIdp(String organizationId, String idpId) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT * FROM sys_org_idp
                WHERE id = ? AND organization_id = ?
                """, idpId, organizationId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "身份源不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    // ---------------------------------------------------------------- validation / normalization

    private record IdpValues(String name, String type, String mode, String endpoint,
                             String clientId, String configJson, int priority) {
    }

    private IdpValues idpValues(IdpRequest request, Map<String, Object> existing) {
        String name;
        if (request.name() != null) {
            name = requiredText(request.name(), "身份源名称不能为空", 160);
        } else if (existing != null) {
            name = String.valueOf(existing.get("name"));
        } else {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源名称不能为空");
        }
        String type = request.type() == null
                ? existing == null ? null : String.valueOf(existing.get("type"))
                : request.type().strip().toUpperCase(Locale.ROOT);
        if (type == null || !IDP_TYPES.contains(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源类型不合法");
        }
        String previousType = existing == null ? null : String.valueOf(existing.get("type"));
        String mode = normalizeMode(request.mode(), type, previousType, existing);
        String endpoint = request.endpoint() == null
                ? existing == null ? null : (String) existing.get("endpoint")
                : optionalText(request.endpoint(), 500, "服务地址过长");
        if (endpoint == null && "FEISHU".equals(type)) {
            endpoint = "https://open.feishu.cn";
        }
        if (endpoint == null && "TODAY_CAMPUS".equals(type)) {
            endpoint = "https://api.campushoy.com";
        }
        if (endpoint == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务地址不能为空");
        }
        String clientId = request.clientId() == null
                ? existing == null ? null : (String) existing.get("client_id")
                : optionalText(request.clientId(), 200, "Client ID 过长");
        if (requiresClientId(type) && clientId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "该身份源类型需要 Client ID");
        }
        int priority = request.priority() == null
                ? existing == null ? 100 : number(existing.get("priority"))
                : request.priority();
        if (priority < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "优先级不能为负数");
        }
        String configJson = request.config() == null
                ? existing == null ? null : (String) existing.get("config_json")
                : configJson(request.config());
        return new IdpValues(name, type, mode, endpoint, clientId, configJson, priority);
    }

    private String normalizeMode(String requested, String type, String previousType,
                                 Map<String, Object> existing) {
        String expected = "LDAP".equals(type) ? "FORM" : "REDIRECT";
        String mode;
        if (requested != null) {
            mode = requested.strip().toUpperCase(Locale.ROOT);
        } else if (existing == null || !type.equals(previousType)) {
            mode = expected;
        } else {
            mode = String.valueOf(existing.get("mode"));
        }
        if (mode == null) {
            return expected;
        }
        if (!"REDIRECT".equals(mode) && !"FORM".equals(mode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源模式不合法");
        }
        if (!expected.equals(mode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "LDAP 只能使用 FORM，其它身份源只能使用 REDIRECT");
        }
        return mode;
    }

    private boolean requiresClientId(String type) {
        return List.of("FEISHU", "WECOM", "TODAY_CAMPUS", "OAUTH2", "OIDC", "SAML").contains(type);
    }

    private String state(IdpValues values, boolean enabled) {
        if (!enabled) {
            return "DISABLED";
        }
        if (values.endpoint() == null || (requiresClientId(values.type()) && values.clientId() == null)) {
            return "UNKNOWN";
        }
        return "READY";
    }

    private void insertIdp(String id, String organizationId, IdpValues values,
                           String secretCipher, boolean enabled, boolean isDefault, String note) {
        jdbc.update("""
                INSERT INTO sys_org_idp(
                    id, organization_id, name, type, mode, endpoint, client_id,
                    secret_cipher, config_json, priority, is_default, enabled,
                    state, sync_state, sync_note, last_note, last_checked_at,
                    created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, datetime('now'),
                        datetime('now'), datetime('now'), 0)
                """, id, organizationId, values.name(), values.type(), values.mode(),
                values.endpoint(), values.clientId(), secretCipher, values.configJson(),
                values.priority(), isDefault ? 1 : 0, enabled ? 1 : 0,
                state(values, enabled), note, note);
    }

    private String normalizeCode(String code) {
        String value = requiredText(code, "组织 code 不能为空", 64).toLowerCase(Locale.ROOT);
        if (!CODE_PATTERN.matcher(value).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "组织 code 只能包含小写字母、数字、下划线和中划线");
        }
        return value;
    }

    private String normalizeStatus(String status, String fallback) {
        String value = status == null || status.isBlank()
                ? fallback : status.strip().toUpperCase(Locale.ROOT);
        if (!ORG_STATUSES.contains(value)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "组织状态不合法");
        }
        return value;
    }

    private String normalizeUscc(String value) {
        String uscc = optionalText(value, 64, "统一社会信用代码过长");
        return uscc == null ? null : uscc.toUpperCase(Locale.ROOT);
    }

    private String normalizeDomain(String value) {
        String domain = requiredText(value, "组织域名不能为空", 255)
                .toLowerCase(Locale.ROOT);
        if (domain.endsWith(".")) {
            domain = domain.substring(0, domain.length() - 1);
        }
        if (!DOMAIN_PATTERN.matcher(domain).matches()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "组织域名格式不正确");
        }
        return domain;
    }

    // ---------------------------------------------------------------- database helpers

    private void ensureCodeAvailable(String code, String excludeId) {
        long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_organization WHERE code = ? AND (? IS NULL OR id <> ?)
                """, Long.class, code, excludeId, excludeId);
        if (count > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "组织 code 已存在");
        }
    }

    private void ensureUsccAvailable(String uscc, String excludeId) {
        if (uscc == null) {
            return;
        }
        long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_organization
                WHERE unified_social_credit_code = ? AND (? IS NULL OR id <> ?)
                """, Long.class, uscc, excludeId, excludeId);
        if (count > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "统一社会信用代码已存在");
        }
    }

    private void ensureDomainAvailable(String domain, String excludeId) {
        long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_organization_domain
                WHERE domain = ? AND (? IS NULL OR id <> ?)
                """, Long.class, domain, excludeId, excludeId);
        if (count > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "组织域名已存在");
        }
    }

    private void ensureIdpNameAvailable(String organizationId, String name, String excludeId) {
        long count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_org_idp
                WHERE organization_id = ? AND name = ? AND (? IS NULL OR id <> ?)
                """, Long.class, organizationId, name, excludeId, excludeId);
        if (count > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "同一组织下身份源名称不能重复");
        }
    }

    private long countDomains(String organizationId) {
        return jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_organization_domain WHERE organization_id = ?",
                Long.class, organizationId);
    }

    private void clearPrimaryDomain(String organizationId, String excludeId) {
        jdbc.update("""
                UPDATE sys_organization_domain SET is_primary = 0
                WHERE organization_id = ? AND (? IS NULL OR id <> ?)
                """, organizationId, excludeId, excludeId);
    }

    private boolean hasPrimaryDomain(String organizationId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_organization_domain
                WHERE organization_id = ? AND is_primary = 1
                """, Long.class, organizationId) > 0;
    }

    private void promoteFirstDomain(String organizationId) {
        if (hasPrimaryDomain(organizationId)) {
            return;
        }
        jdbc.update("""
                UPDATE sys_organization_domain
                   SET is_primary = 1
                 WHERE id = (
                     SELECT id FROM sys_organization_domain
                     WHERE organization_id = ?
                     ORDER BY created_at, id LIMIT 1
                 )
                """, organizationId);
    }

    private long countEnabledIdps(String organizationId, String excludeId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_org_idp
                WHERE organization_id = ? AND enabled = 1 AND (? IS NULL OR id <> ?)
                """, Long.class, organizationId, excludeId, excludeId);
    }

    private boolean hasDefaultIdp(String organizationId, String excludeId) {
        return jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_org_idp
                WHERE organization_id = ? AND is_default = 1 AND enabled = 1
                  AND (? IS NULL OR id <> ?)
                """, Long.class, organizationId, excludeId, excludeId) > 0;
    }

    private void clearDefaultIdp(String organizationId, String excludeId) {
        jdbc.update("""
                UPDATE sys_org_idp
                   SET is_default = 0, sync_state = 'PENDING',
                       sync_note = '默认登录方式已变更', synced_at = NULL,
                       updated_at = datetime('now'), version = version + 1
                 WHERE organization_id = ? AND is_default = 1 AND enabled = 1
                   AND (? IS NULL OR id <> ?)
                """, organizationId, excludeId, excludeId);
    }

    // ---------------------------------------------------------------- json / text helpers

    private String configJson(Map<String, Object> config) {
        try {
            ensureNoSensitiveConfig(config);
            return JSON.writeValueAsString(config == null ? Map.of() : config);
        } catch (ApiException exception) {
            throw exception;
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "身份源配置无法序列化");
        }
    }

    private void ensureNoSensitiveConfig(Object value) {
        if (value instanceof Map<?, ?> map) {
            for (Map.Entry<?, ?> entry : map.entrySet()) {
                String key = String.valueOf(entry.getKey()).toLowerCase(Locale.ROOT);
                if (SENSITIVE_CONFIG_KEYS.contains(key)) {
                    throw new ApiException(HttpStatus.BAD_REQUEST,
                            "协议参数不能包含密钥字段，请使用 secret 字段");
                }
                ensureNoSensitiveConfig(entry.getValue());
            }
        } else if (value instanceof Iterable<?> iterable) {
            for (Object item : iterable) {
                ensureNoSensitiveConfig(item);
            }
        }
    }

    private Map<String, Object> parseConfig(Object value) {
        if (value == null || String.valueOf(value).isBlank()) {
            return Map.of();
        }
        try {
            return JSON.readValue(String.valueOf(value), new TypeReference<Map<String, Object>>() {
            });
        } catch (Exception exception) {
            Map<String, Object> fallback = new LinkedHashMap<>();
            fallback.put("raw", String.valueOf(value));
            return fallback;
        }
    }

    private String requiredText(String value, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        String text = value.strip();
        if (text.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return text;
    }

    private String optionalText(String value, int maxLength, String message) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String text = value.strip();
        if (text.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return text;
    }

    private int number(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }
}