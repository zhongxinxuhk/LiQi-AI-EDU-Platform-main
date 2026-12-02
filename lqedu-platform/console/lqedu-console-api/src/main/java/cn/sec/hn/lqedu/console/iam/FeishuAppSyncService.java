package cn.sec.hn.lqedu.console.iam;

import cn.sec.hn.lqedu.console.security.SecretCodec;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Service;
import org.springframework.web.client.RestClient;

import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.ArrayList;
import java.util.Base64;
import java.util.List;
import java.util.Map;

/**
 * 把控制台登记的组织飞书应用推送到 lqedu-iam。
 *
 * <p>控制台是配置入口，IAM 是运行期注册表。推送失败不阻塞控制台保存，
 * 渠道会标记为 FAILED/待同步，可由管理员重试；IAM 继续使用上一次成功快照。
 */
@Service
public class FeishuAppSyncService {

    private static final Logger log = LoggerFactory.getLogger(FeishuAppSyncService.class);
    private static final int MAX_NOTE = 480;

    public record SyncItem(String channelId, String organization, String appId,
                           String appSecret, boolean enabled) {
    }

    public record SyncResult(boolean synced, int appCount, String message) {
    }

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final RestClient restClient;
    private final String adminUrl;
    private final String username;
    private final String password;

    public FeishuAppSyncService(
            JdbcTemplate jdbc,
            SecretCodec secrets,
            @Value("${lqedu.iam.admin-url:http://127.0.0.1:8081}") String adminUrl,
            @Value("${lqedu.iam.admin-username:${LQEDU_ADMIN_USERNAME:admin}}") String username,
            @Value("${lqedu.iam.admin-password:${LQEDU_ADMIN_PASSWORD:admin}}") String password
    ) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.adminUrl = trimTrailingSlash(adminUrl);
        this.username = username;
        this.password = password;

        SimpleClientHttpRequestFactory factory = new SimpleClientHttpRequestFactory();
        factory.setConnectTimeout(Duration.ofSeconds(2));
        factory.setReadTimeout(Duration.ofSeconds(3));
        this.restClient = RestClient.builder().requestFactory(factory).build();
    }

    public SyncResult syncAll() {
        try {
            List<SyncItem> items = collectItems();
            restClient.put()
                    .uri(adminUrl + "/api/admin/iam/idp/feishu/apps")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(headers -> {
                        if (username != null && !username.isBlank()
                                && password != null && !password.isBlank()) {
                            String token = Base64.getEncoder().encodeToString(
                                    (username + ":" + password).getBytes(StandardCharsets.UTF_8));
                            headers.set("Authorization", "Basic " + token);
                        }
                    })
                    .body(items)
                    .retrieve()
                    .toBodilessEntity();

            String message = items.isEmpty()
                    ? "已清空 IAM 飞书应用（当前无启用的登录应用）"
                    : "已同步 " + items.size() + " 个飞书应用";
            mark("SYNCED", message);
            return new SyncResult(true, items.size(), message);
        } catch (Exception exception) {
            String message = "同步 IAM 失败：" + rootMessage(exception);
            log.warn("Feishu app sync failed: {}", message, exception);
            mark("FAILED", message);
            return new SyncResult(false, 0, message);
        }
    }

    private List<SyncItem> collectItems() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, organization, client_id, secret_cipher
                  FROM sys_iam_channel
                 WHERE type = 'FEISHU' AND scene = 'LOGIN' AND enabled = 1
                 ORDER BY organization, name
                """);
        List<SyncItem> items = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String channelId = text(row.get("id"));
            String name = text(row.get("name"));
            String organization = firstText(text(row.get("organization")), name);
            String appId = text(row.get("client_id"));
            if (appId == null) {
                throw new IllegalStateException("飞书应用「" + name + "」缺少 App ID");
            }
            String appSecret;
            try {
                appSecret = secrets.decrypt(text(row.get("secret_cipher")));
            } catch (RuntimeException exception) {
                throw new IllegalStateException("飞书应用「" + name + "」App Secret 无法解密，请重新填写", exception);
            }
            if (appSecret == null) {
                throw new IllegalStateException("飞书应用「" + name + "」缺少 App Secret");
            }
            if (organization == null) {
                throw new IllegalStateException("飞书应用「" + name + "」缺少所属组织");
            }
            items.add(new SyncItem(channelId, organization, appId, appSecret, true));
        }
        return items;
    }

    private void mark(String state, String note) {
        String message = note == null || note.length() <= MAX_NOTE ? note : note.substring(0, MAX_NOTE);
        if ("SYNCED".equals(state)) {
            jdbc.update("""
                    UPDATE sys_iam_channel
                       SET sync_state = ?, sync_note = ?, synced_at = datetime('now')
                     WHERE type = 'FEISHU'
                    """, state, message);
        } else {
            jdbc.update("""
                    UPDATE sys_iam_channel
                       SET sync_state = ?, sync_note = ?
                     WHERE type = 'FEISHU'
                    """, state, message);
        }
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

    private static String firstText(String... values) {
        for (String value : values) {
            if (value != null && !value.isBlank()) {
                return value;
            }
        }
        return null;
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String text = String.valueOf(value).trim();
        return text.isEmpty() ? null : text;
    }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "http://127.0.0.1:8081";
        }
        return value.endsWith("/") ? value.substring(0, value.length() - 1) : value;
    }
}
