package cn.sec.hn.lqedu.console.notify;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.mail.internet.InternetAddress;
import jakarta.mail.internet.MimeMessage;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.mail.javamail.JavaMailSenderImpl;
import org.springframework.mail.javamail.MimeMessageHelper;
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

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;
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

    public record NotifyTestRequest(String toEmail, String message) {
    }

    private static final List<String> TYPES = List.of("FEISHU_WEBHOOK", "EMAIL");
    private static final List<String> SCENES = List.of("GENERAL", "ALERT", "TASK", "AUDIT", "TEACHING");
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final HttpClient HTTP = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(6))
            .build();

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
                "EMAIL".equals(normalized.type()) && normalized.smtpPassword() != null
                        ? secrets.encrypt(normalized.smtpPassword().strip()) : null,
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
            smtpPasswordCipher = secrets.encrypt(request.smtpPassword().strip());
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

    @PostMapping("/{id}/test")
    public Map<String, Object> test(@PathVariable String id,
                                    @RequestBody(required = false) NotifyTestRequest request,
                                    HttpServletRequest httpRequest) {
        Map<String, Object> channel = getRaw(id);
        String type = String.valueOf(channel.get("type"));
        String name = String.valueOf(channel.get("name"));
        boolean enabled = number(channel.get("enabled"), 1) == 1;
        String customMsg = request == null ? null : trim(request.message());
        String bodyText = customMsg != null ? customMsg
                : "FORGE AI LAB 底座通知渠道「" + name + "」连通性测试消息（" + Instant.now() + "）";

        long started = System.nanoTime();
        boolean ok;
        String detail;
        String target;

        if ("FEISHU_WEBHOOK".equals(type)) {
            String cipher = (String) channel.get("webhook_cipher");
            if (cipher == null || cipher.isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "飞书 WebHook 地址尚未配置");
            }
            String webhookUrl = secrets.decrypt(cipher);
            target = maskWebhook(webhookUrl);
            try {
                String payload = JSON.writeValueAsString(Map.of(
                        "msg_type", "text",
                        "content", Map.of("text", bodyText)));
                HttpRequest req = HttpRequest.newBuilder(URI.create(webhookUrl))
                        .timeout(Duration.ofSeconds(8))
                        .header("Content-Type", "application/json; charset=UTF-8")
                        .POST(HttpRequest.BodyPublishers.ofString(payload, StandardCharsets.UTF_8))
                        .build();
                HttpResponse<String> resp = HTTP.send(req, HttpResponse.BodyHandlers.ofString(StandardCharsets.UTF_8));
                if (resp.statusCode() >= 200 && resp.statusCode() < 300) {
                    JsonNode root = parseJsonOrNull(resp.body());
                    int code = root == null ? 0
                            : root.has("code") ? root.path("code").asInt(0)
                            : root.has("StatusCode") ? root.path("StatusCode").asInt(0) : 0;
                    if (code == 0) {
                        ok = true;
                        detail = "飞书 WebHook 测试消息发送成功（HTTP " + resp.statusCode() + "）";
                    } else {
                        ok = false;
                        String errMsg = root.has("msg") ? root.path("msg").asText("")
                                : root.path("StatusMessage").asText("");
                        detail = "飞书返回错误码 " + code + (errMsg.isBlank() ? "" : "：" + errMsg);
                    }
                } else {
                    ok = false;
                    detail = "飞书 WebHook 返回 HTTP " + resp.statusCode();
                }
            } catch (Exception ex) {
                ok = false;
                detail = "飞书 WebHook 请求失败：" + rootCauseMessage(ex);
            }
        } else {
            String fromAddress = trim((String) channel.get("from_address"));
            String toEmail = request == null ? null : trim(request.toEmail());
            if (toEmail == null) {
                toEmail = fromAddress;
            }
            if (toEmail == null || !toEmail.contains("@")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "请输入有效的测试收件邮箱");
            }
            target = toEmail;
            try {
                JavaMailSenderImpl sender = buildMailSender(channel);
                MimeMessage mime = sender.createMimeMessage();
                MimeMessageHelper helper = new MimeMessageHelper(mime, false, StandardCharsets.UTF_8.name());
                String fromName = trim((String) channel.get("from_name"));
                if (fromName != null) {
                    helper.setFrom(new InternetAddress(fromAddress, fromName, StandardCharsets.UTF_8.name()));
                } else {
                    helper.setFrom(fromAddress);
                }
                helper.setTo(toEmail);
                helper.setSubject("FORGE AI LAB 底座通知通道测试邮件 - " + name);
                helper.setText(bodyText, false);
                sender.send(mime);
                ok = true;
                detail = "测试邮件已发送至 " + toEmail;
                jdbc.update("UPDATE sys_notify_channel SET sent_today = sent_today + 1 WHERE id = ?", id);
            } catch (Exception ex) {
                ok = false;
                detail = "SMTP 测试发送失败：" + rootCauseMessage(ex);
            }
        }

        long latencyMs = Math.max(1L, (System.nanoTime() - started) / 1_000_000L);
        String nextState = !enabled ? "DISABLED" : (ok ? "READY" : "UNKNOWN");
        String note = detail.length() > 400 ? detail.substring(0, 400) : detail;
        jdbc.update("""
                UPDATE sys_notify_channel
                   SET state = ?, last_note = ?, last_checked_at = datetime('now'),
                       updated_at = datetime('now')
                 WHERE id = ?
                """, nextState, note, id);

        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", ok);
        result.put("channelId", id);
        result.put("type", type);
        result.put("target", target);
        result.put("latencyMs", latencyMs);
        result.put("message", detail);
        audit.record(httpRequest, "NOTIFY_CHANNEL_TEST", "NOTIFY_CHANNEL", id, null, result);
        return result;
    }

    private JavaMailSenderImpl buildMailSender(Map<String, Object> channel) {
        String host = trim((String) channel.get("smtp_host"));
        if (host == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SMTP 主机未配置");
        }
        int port = number(channel.get("smtp_port"), 465);
        String fromAddress = trim((String) channel.get("from_address"));
        String username = trim((String) channel.get("smtp_username"));
        if (username == null) {
            username = fromAddress;
        }
        String pwdCipher = (String) channel.get("smtp_password_cipher");
        String password = (pwdCipher == null || pwdCipher.isBlank()) ? null : secrets.decrypt(pwdCipher);
        if (password != null) {
            password = password.strip();
        }
        boolean ssl = number(channel.get("ssl_enabled"), 1) == 1;
        boolean starttls = !ssl && number(channel.get("starttls_enabled"), 0) == 1;

        JavaMailSenderImpl sender = new JavaMailSenderImpl();
        sender.setHost(host);
        sender.setPort(port);
        sender.setDefaultEncoding(StandardCharsets.UTF_8.name());
        if (username != null) {
            sender.setUsername(username);
        }
        if (password != null) {
            sender.setPassword(password);
        }
        Properties props = sender.getJavaMailProperties();
        props.put("mail.transport.protocol", "smtp");
        props.put("mail.smtp.auth", String.valueOf(username != null && password != null));
        props.put("mail.smtp.ssl.enable", String.valueOf(ssl));
        props.put("mail.smtp.ssl.trust", host);
        props.put("mail.smtp.starttls.enable", String.valueOf(starttls));
        props.put("mail.smtp.connectiontimeout", "6000");
        props.put("mail.smtp.timeout", "8000");
        props.put("mail.smtp.writetimeout", "8000");
        return sender;
    }

    private JsonNode parseJsonOrNull(String body) {
        if (body == null || body.isBlank()) {
            return null;
        }
        try {
            return JSON.readTree(body);
        } catch (Exception ignored) {
            return null;
        }
    }

    private String maskWebhook(String url) {
        if (url == null || url.length() <= 24) {
            return "feishu-webhook";
        }
        return url.substring(0, Math.min(36, url.length())) + "...";
    }

    private String rootCauseMessage(Throwable ex) {
        Throwable cur = ex;
        while (cur.getCause() != null && cur.getCause() != cur) {
            cur = cur.getCause();
        }
        String msg = cur.getMessage();
        return (msg == null || msg.isBlank()) ? cur.getClass().getSimpleName() : msg;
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