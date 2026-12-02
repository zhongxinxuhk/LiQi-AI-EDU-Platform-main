package cn.sec.hn.lqedu.console.notify;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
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

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/v1/notifications")
public class NotificationController {

    public record NotifyChannelRequest(
            String name, String type, String scene, Boolean enabled,
            String webhookUrl,
            String smtpHost, Integer smtpPort, String smtpUsername, String smtpPassword,
            String fromAddress, String fromName,
            Boolean sslEnabled, Boolean starttlsEnabled,
            Integer dailyLimit, Integer priority,
            List<String> serviceIds) {
    }

    private static final List<String> TYPES = List.of("FEISHU_WEBHOOK", "EMAIL");
    private static final List<String> SCENES = List.of("GENERAL", "ALERT", "TASK", "AUDIT", "TEACHING");

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final AuditService audit;

    public NotificationController(JdbcTemplate jdbc, SecretCodec secrets, AuditService audit) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, type, scene, enabled, webhook_cipher, smtp_host, smtp_port,
                       smtp_username, smtp_password_cipher, from_address, from_name,
                       ssl_enabled, starttls_enabled, daily_limit, sent_today, priority,
                       state, last_note, last_checked_at, created_at, updated_at
                FROM sys_notify_channel ORDER BY type, priority, name
                """);
        return views(rows);
    }

    @GetMapping("/pools")
    public List<Map<String, Object>> pools() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT b.service_id, s.name AS service_name, c.id AS channel_id, c.name AS channel_name,
                       c.daily_limit, c.sent_today, c.priority
                FROM sys_notify_binding b
                JOIN sys_notify_channel c ON c.id = b.channel_id
                JOIN sys_service s ON s.id = b.service_id
                WHERE c.type = 'EMAIL' AND c.enabled = 1
                ORDER BY b.service_id, c.priority, c.name
                """);
        Map<String, Map<String, Object>> pools = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            String serviceId = String.valueOf(row.get("service_id"));
            Map<String, Object> pool = pools.computeIfAbsent(serviceId, key -> {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("service_id", serviceId);
                item.put("service_name", row.get("service_name"));
                item.put("email_count", 0);
                item.put("total_limit", 0);
                item.put("remaining_quota", 0);
                item.put("channels", new ArrayList<Map<String, Object>>());
                return item;
            });
            int limit = number(row.get("daily_limit"), 0);
            int used = number(row.get("sent_today"), 0);
            int remaining = Math.max(0, limit - used);
            pool.put("email_count", number(pool.get("email_count"), 0) + 1);
            pool.put("total_limit", number(pool.get("total_limit"), 0) + limit);
            pool.put("remaining_quota", number(pool.get("remaining_quota"), 0) + remaining);
            @SuppressWarnings("unchecked")
            List<Map<String, Object>> channels = (List<Map<String, Object>>) pool.get("channels");
            Map<String, Object> channel = new LinkedHashMap<>();
            channel.put("id", row.get("channel_id"));
            channel.put("name", row.get("channel_name"));
            channel.put("daily_limit", limit);
            channel.put("sent_today", used);
            channel.put("remaining_quota", remaining);
            channel.put("priority", row.get("priority"));
            channels.add(channel);
        }
        return pools.values().stream()
                .filter(pool -> number(pool.get("email_count"), 0) >= 2)
                .toList();
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    @Transactional
    public Map<String, Object> create(@RequestBody NotifyChannelRequest request,
                                      HttpServletRequest httpRequest) {
        NotifyChannelRequest normalized = normalize(request, true);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_notify_channel(
                    id, name, type, scene, enabled, webhook_cipher, smtp_host, smtp_port,
                    smtp_username, smtp_password_cipher, from_address, from_name,
                    ssl_enabled, starttls_enabled, daily_limit, sent_today, priority,
                    state, last_note, last_checked_at, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, 0, ?, ?, ?, datetime('now'),
                        datetime('now'), datetime('now'), 0)
                """, id, normalized.name(), normalized.type(), normalized.scene(),
                normalized.enabled() ? 1 : 0,
                "FEISHU_WEBHOOK".equals(normalized.type()) ? secrets.encrypt(normalized.webhookUrl()) : null,
                normalized.smtpHost(), normalized.smtpPort(), normalized.smtpUsername(),
                "EMAIL".equals(normalized.type()) ? secrets.encrypt(normalized.smtpPassword()) : null,
                normalized.fromAddress(), normalized.fromName(),
                normalized.sslEnabled() ? 1 : 0, normalized.starttlsEnabled() ? 1 : 0,
                normalized.dailyLimit(), normalized.priority(), state(normalized.enabled()),
                "配置已保存");
        replaceBindings(id, normalized.serviceIds());
        Map<String, Object> saved = getView(id);
        audit.record(httpRequest, "NOTIFY_CHANNEL_CREATE", "NOTIFY_CHANNEL", id, null, saved);
        return saved;
    }

    @PutMapping("/{id}")
    @Transactional
    public Map<String, Object> update(@PathVariable String id, @RequestBody NotifyChannelRequest request,
                                      HttpServletRequest httpRequest) {
        Map<String, Object> before = getView(id);
        Map<String, Object> existing = getRaw(id);
        NotifyChannelRequest merged = new NotifyChannelRequest(
                request.name() == null ? String.valueOf(existing.get("name")) : request.name(),
                request.type() == null ? String.valueOf(existing.get("type")) : request.type(),
                request.scene() == null ? String.valueOf(existing.get("scene")) : request.scene(),
                request.enabled() == null ? ((Number) existing.get("enabled")).intValue() == 1 : request.enabled(),
                request.webhookUrl(),
                request.smtpHost() == null ? (String) existing.get("smtp_host") : request.smtpHost(),
                request.smtpPort() == null ? integer(existing.get("smtp_port")) : request.smtpPort(),
                request.smtpUsername() == null ? (String) existing.get("smtp_username") : request.smtpUsername(),
                request.smtpPassword(),
                request.fromAddress() == null ? (String) existing.get("from_address") : request.fromAddress(),
                request.fromName() == null ? (String) existing.get("from_name") : request.fromName(),
                request.sslEnabled() == null ? integer(existing.get("ssl_enabled")) == 1 : request.sslEnabled(),
                request.starttlsEnabled() == null
                        ? integer(existing.get("starttls_enabled")) == 1 : request.starttlsEnabled(),
                request.dailyLimit() == null ? integer(existing.get("daily_limit")) : request.dailyLimit(),
                request.priority() == null ? integer(existing.get("priority")) : request.priority(),
                request.serviceIds());
        NotifyChannelRequest normalized = normalize(merged, false);

        String webhookCipher = (String) existing.get("webhook_cipher");
        if (request.webhookUrl() != null && !request.webhookUrl().isBlank()) {
            webhookCipher = secrets.encrypt(request.webhookUrl().strip());
        }
        if ("FEISHU_WEBHOOK".equals(normalized.type()) && webhookCipher == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "飞书 WebHook 地址不能为空");
        }
        String smtpPasswordCipher = (String) existing.get("smtp_password_cipher");
        if (request.smtpPassword() != null && !request.smtpPassword().isBlank()) {
            smtpPasswordCipher = secrets.encrypt(request.smtpPassword());
        }

        jdbc.update("""
                UPDATE sys_notify_channel SET name = ?, type = ?, scene = ?, enabled = ?,
                       webhook_cipher = ?, smtp_host = ?, smtp_port = ?, smtp_username = ?,
                       smtp_password_cipher = ?, from_address = ?, from_name = ?,
                       ssl_enabled = ?, starttls_enabled = ?, daily_limit = ?, priority = ?,
                       state = ?, last_note = ?, last_checked_at = datetime('now'),
                       updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, normalized.name(), normalized.type(), normalized.scene(),
                normalized.enabled() ? 1 : 0, webhookCipher, normalized.smtpHost(),
                normalized.smtpPort(), normalized.smtpUsername(), smtpPasswordCipher,
                normalized.fromAddress(), normalized.fromName(), normalized.sslEnabled() ? 1 : 0,
                normalized.starttlsEnabled() ? 1 : 0, normalized.dailyLimit(), normalized.priority(),
                state(normalized.enabled()), "配置已更新", id);
        if (request.serviceIds() != null) {
            replaceBindings(id, normalized.serviceIds());
        }
        Map<String, Object> after = getView(id);
        audit.record(httpRequest, "NOTIFY_CHANNEL_UPDATE", "NOTIFY_CHANNEL", id, before, after);
        return after;
    }

    @DeleteMapping("/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    @Transactional
    public void delete(@PathVariable String id, HttpServletRequest request) {
        Map<String, Object> before = getView(id);
        int rows = jdbc.update("DELETE FROM sys_notify_channel WHERE id = ?", id);
        if (rows == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "通知渠道不存在");
        }
        audit.record(request, "NOTIFY_CHANNEL_DELETE", "NOTIFY_CHANNEL", id, before, null);
    }

    private List<Map<String, Object>> views(List<Map<String, Object>> rows) {
        if (rows.isEmpty()) {
            return rows;
        }
        List<String> ids = rows.stream().map(row -> String.valueOf(row.get("id"))).toList();
        String placeholders = String.join(",", ids.stream().map(id -> "?").toList());
        List<Map<String, Object>> bindings = jdbc.queryForList("""
                SELECT b.channel_id, b.service_id, s.name AS service_name
                FROM sys_notify_binding b
                JOIN sys_service s ON s.id = b.service_id
                WHERE b.channel_id IN (%s)
                ORDER BY s.name
                """.formatted(placeholders), ids.toArray());
        Map<String, List<Map<String, Object>>> byChannel = new LinkedHashMap<>();
        for (Map<String, Object> binding : bindings) {
            byChannel.computeIfAbsent(String.valueOf(binding.get("channel_id")), key -> new ArrayList<>())
                    .add(binding);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> view = new LinkedHashMap<>(row);
            Object webhook = view.remove("webhook_cipher");
            Object smtpPassword = view.remove("smtp_password_cipher");
            view.put("has_secret", webhook != null || smtpPassword != null);
            List<Map<String, Object>> channelBindings =
                    byChannel.getOrDefault(String.valueOf(row.get("id")), List.of());
            view.put("service_ids", channelBindings.stream().map(b -> b.get("service_id")).toList());
            view.put("service_names", channelBindings.stream().map(b -> b.get("service_name")).toList());
            result.add(view);
        }
        return result;
    }

    private Map<String, Object> getView(String id) {
        Map<String, Object> raw = getRaw(id);
        return views(List.of(raw)).get(0);
    }

    private Map<String, Object> getRaw(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_notify_channel WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "通知渠道不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private void replaceBindings(String channelId, List<String> serviceIds) {
        jdbc.update("DELETE FROM sys_notify_binding WHERE channel_id = ?", channelId);
        if (serviceIds == null) {
            return;
        }
        for (String serviceId : serviceIds.stream().filter(id -> id != null && !id.isBlank()).distinct().toList()) {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sys_service WHERE id = ?", Integer.class, serviceId);
            if (count == null || count == 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "服务不存在：" + serviceId);
            }
            jdbc.update("""
                    INSERT INTO sys_notify_binding(id, channel_id, service_id, created_at)
                    VALUES (?, ?, ?, datetime('now'))
                    """, UUID.randomUUID().toString(), channelId, serviceId);
        }
    }

    private NotifyChannelRequest normalize(NotifyChannelRequest request, boolean creating) {
        if (request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "通知渠道名称不能为空");
        }
        String type = request.type() == null ? "" : request.type().toUpperCase(Locale.ROOT);
        if (!TYPES.contains(type)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "通知渠道类型不合法");
        }
        String scene = request.scene() == null ? "GENERAL" : request.scene().toUpperCase(Locale.ROOT);
        if (!SCENES.contains(scene)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "应用场景不合法");
        }
        String webhook = trim(request.webhookUrl());
        if ("FEISHU_WEBHOOK".equals(type)) {
            if (creating && webhook == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "飞书 WebHook 地址不能为空");
            }
            if (webhook != null && !webhook.startsWith("http://") && !webhook.startsWith("https://")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "飞书 WebHook 必须是 http/https 地址");
            }
        }
        String smtpHost = trim(request.smtpHost());
        String fromAddress = trim(request.fromAddress());
        if ("EMAIL".equals(type)) {
            if (smtpHost == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "SMTP 主机不能为空");
            }
            if (fromAddress == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "发件邮箱不能为空");
            }
        }
        int port = request.smtpPort() == null ? 465 : request.smtpPort();
        if (port < 1 || port > 65535) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SMTP 端口不合法");
        }
        int dailyLimit = request.dailyLimit() == null ? 400 : Math.max(1, request.dailyLimit());
        int priority = request.priority() == null ? 100 : Math.max(0, request.priority());
        return new NotifyChannelRequest(request.name().strip(), type, scene,
                request.enabled() == null || request.enabled(),
                webhook, smtpHost, port, trim(request.smtpUsername()), request.smtpPassword(),
                fromAddress, trim(request.fromName()),
                request.sslEnabled() == null || request.sslEnabled(),
                request.starttlsEnabled() != null && request.starttlsEnabled(),
                dailyLimit, priority, request.serviceIds());
    }

    private String state(boolean enabled) {
        return enabled ? "READY" : "DISABLED";
    }

    private String trim(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private int number(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private Integer integer(Object value) {
        return value instanceof Number number ? number.intValue() : null;
    }
}