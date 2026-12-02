package cn.sec.hn.lqedu.console.iam;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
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

@RestController
@RequestMapping("/api/v1/iam/channels")
public class IamChannelController {

    public record IamChannelRequest(String name, String type, String scene, String organization,
                                    String endpoint, String clientId, String secret, Boolean enabled) {
    }

    private static final List<String> TYPES = List.of("FEISHU", "WECOM", "LDAP", "OIDC", "SAML");
    private static final List<String> SCENES = List.of("LOGIN", "SYNC", "GENERAL");

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final AuditService audit;
    private final FeishuAppSyncService feishuAppSync;

    public IamChannelController(JdbcTemplate jdbc, SecretCodec secrets, AuditService audit,
                                FeishuAppSyncService feishuAppSync) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.audit = audit;
        this.feishuAppSync = feishuAppSync;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT id, name, organization, type, scene, endpoint, client_id, enabled,
                       state, sync_state, sync_note, synced_at, last_note,
                       last_checked_at, (secret_cipher IS NOT NULL) AS has_secret,
                       created_at, updated_at
                FROM sys_iam_channel ORDER BY type, organization, name
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody IamChannelRequest request,
                                      HttpServletRequest httpRequest) {
        IamChannelRequest normalized = normalize(request);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_iam_channel(id, name, organization, type, scene, endpoint,
                                            client_id, secret_cipher, enabled, state,
                                            sync_state, last_note, last_checked_at,
                                            created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 'PENDING', ?, datetime('now'),
                        datetime('now'), datetime('now'), 0)
                """, id, normalized.name(), normalized.organization(), normalized.type(),
                normalized.scene(), normalized.endpoint(), normalized.clientId(),
                secrets.encrypt(normalized.secret()), normalized.enabled() ? 1 : 0,
                state(normalized), "配置已保存");
        syncIfFeishu(normalized.type());
        Map<String, Object> saved = getRawView(id);
        audit.record(httpRequest, "IAM_CHANNEL_CREATE", "IAM_CHANNEL", id, null, saved);
        return saved;
    }

    @PutMapping("/{id}")
    public Map<String, Object> update(@PathVariable String id, @RequestBody IamChannelRequest request,
                                      HttpServletRequest httpRequest) {
        Map<String, Object> before = get(id);
        Map<String, Object> existing = getRaw(id);
        IamChannelRequest merged = new IamChannelRequest(
                request.name() == null ? String.valueOf(existing.get("name")) : request.name(),
                request.type() == null ? String.valueOf(existing.get("type")) : request.type(),
                request.scene() == null ? String.valueOf(existing.get("scene")) : request.scene(),
                request.organization() == null ? (String) existing.get("organization") : request.organization(),
                request.endpoint() == null ? (String) existing.get("endpoint") : request.endpoint(),
                request.clientId() == null ? (String) existing.get("client_id") : request.clientId(),
                request.secret(),
                request.enabled() == null ? ((Number) existing.get("enabled")).intValue() == 1 : request.enabled());
        IamChannelRequest normalized = normalize(merged);
        String secretCipher;
        if (request.secret() == null || request.secret().isBlank()) {
            secretCipher = (String) existing.get("secret_cipher");
        } else {
            secretCipher = secrets.encrypt(request.secret());
        }
        jdbc.update("""
                UPDATE sys_iam_channel SET name = ?, organization = ?, type = ?, scene = ?,
                       endpoint = ?, client_id = ?, secret_cipher = ?, enabled = ?, state = ?,
                       sync_state = 'PENDING', sync_note = NULL, last_note = ?,
                       last_checked_at = datetime('now'), updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, normalized.name(), normalized.organization(), normalized.type(),
                normalized.scene(), normalized.endpoint(), normalized.clientId(), secretCipher,
                normalized.enabled() ? 1 : 0, state(normalized),
                request.secret() == null || request.secret().isBlank() ? "配置已更新" : "凭据已更新", id);
        String previousType = String.valueOf(existing.get("type"));
        if ("FEISHU".equals(previousType) || "FEISHU".equals(normalized.type())) {
            feishuAppSync.syncAll();
        }
        Map<String, Object> after = getRawView(id);
        audit.record(httpRequest, "IAM_CHANNEL_UPDATE", "IAM_CHANNEL", id, before, after);
        return after;
    }

    @PostMapping("/feishu/sync")
    public Map<String, Object> syncFeishu(HttpServletRequest request) {
        FeishuAppSyncService.SyncResult result = feishuAppSync.syncAll();
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("synced", result.synced());
        response.put("app_count", result.appCount());
        response.put("message", result.message());
        audit.record(request, "IAM_FEISHU_SYNC", "IAM_CHANNEL", "feishu", null, response);
        return response;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void delete(@PathVariable String id, HttpServletRequest request) {
        Map<String, Object> before = get(id);
        Map<String, Object> existing = getRaw(id);
        int rows = jdbc.update("DELETE FROM sys_iam_channel WHERE id = ?", id);
        if (rows == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "IAM 渠道不存在");
        }
        if ("FEISHU".equals(String.valueOf(existing.get("type")))) {
            feishuAppSync.syncAll();
        }
        audit.record(request, "IAM_CHANNEL_DELETE", "IAM_CHANNEL", id, before, null);
    }

    private Map<String, Object> get(String id) {
        Map<String, Object> row = getRaw(id);
        Object secret = row.remove("secret_cipher");
        row.put("has_secret", secret != null);
        return row;
    }

    private Map<String, Object> getRawView(String id) {
        Map<String, Object> row = get(id);
        return row;
    }

    private Map<String, Object> getRaw(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_iam_channel WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "IAM 渠道不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private IamChannelRequest normalize(IamChannelRequest request) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "渠道名称不能为空");
        }
        String type = request.type() == null ? "" : request.type().toUpperCase(Locale.ROOT);
        if (!TYPES.contains(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "IAM 渠道类型不合法");
        }
        String scene = request.scene() == null ? "GENERAL" : request.scene().toUpperCase(Locale.ROOT);
        if (!SCENES.contains(scene)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "应用场景不合法");
        }
        String organization = trim(request.organization());
        if (organization == null) {
            organization = request.name().strip();
        }
        String endpoint = trim(request.endpoint());
        if (endpoint == null) {
            if ("FEISHU".equals(type)) {
                endpoint = "https://open.feishu.cn";
            } else {
                throw new ApiException(HttpStatus.BAD_REQUEST, "服务地址不能为空");
            }
        }
        return new IamChannelRequest(request.name().strip(), type, scene, organization,
                endpoint, trim(request.clientId()), request.secret(),
                request.enabled() == null || request.enabled());
    }

    private void syncIfFeishu(String type) {
        if ("FEISHU".equals(type)) {
            feishuAppSync.syncAll();
        }
    }

    private String state(IamChannelRequest request) {
        if (!request.enabled()) {
            return "DISABLED";
        }
        if (request.endpoint() == null || request.endpoint().isBlank()) {
            return "UNKNOWN";
        }
        if (!"LDAP".equals(request.type())
                && (request.clientId() == null || request.clientId().isBlank())) {
            return "UNKNOWN";
        }
        return "READY";
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }
}