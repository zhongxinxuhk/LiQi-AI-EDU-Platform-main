package cn.sec.hn.lqedu.console.service;

import cn.sec.hn.lqedu.console.security.SecretCodec;
import org.springframework.http.HttpHeaders;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.List;
import java.util.Map;

/**
 * 动态解析各服务项的通信地址与认证凭据：
 * 优先使用控制台「服务项」中配置并加密保存的主机地址及 Basic/Token 凭据，
 * 未在页面配置时回退到启动兜底参数，支持修改后无需重启即时生效。
 */
@Component
public class ServiceCredentialResolver {

    public static final String DEFAULT_TOKEN_HEADER = "X-LQEdu-Internal-Token";

    public record Target(String baseUrl, String authType, String username, String secret, String header) {
        public void applyAuth(HttpHeaders headers) {
            if ("BASIC".equals(authType) && hasText(username) && hasText(secret)) {
                headers.setBasicAuth(username, secret);
            } else if ("TOKEN".equals(authType) && hasText(secret)) {
                String headerName = hasText(header) ? header.trim() : DEFAULT_TOKEN_HEADER;
                if (HttpHeaders.AUTHORIZATION.equalsIgnoreCase(headerName)) {
                    headers.set(HttpHeaders.AUTHORIZATION,
                            secret.startsWith("Bearer ") ? secret : "Bearer " + secret);
                } else {
                    headers.set(headerName, secret);
                }
            }
        }
    }

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;

    public ServiceCredentialResolver(JdbcTemplate jdbc, SecretCodec secrets) {
        this.jdbc = jdbc;
        this.secrets = secrets;
    }

    public Target resolve(String serviceCode, String fallbackUrl,
                          String fallbackUsername, String fallbackPassword) {
        String baseUrl = trimTrailingSlash(fallbackUrl);
        String authType = (hasText(fallbackUsername) && hasText(fallbackPassword)) ? "BASIC" : "NONE";
        String username = fallbackUsername;
        String secret = fallbackPassword;
        String header = null;

        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT endpoint, auth_type, auth_username, auth_secret_cipher, auth_header
                  FROM sys_service
                 WHERE code = ?
                """, serviceCode);
        if (!rows.isEmpty()) {
            Map<String, Object> row = rows.get(0);
            String endpoint = text(row.get("endpoint"));
            if (hasText(endpoint)) {
                baseUrl = trimTrailingSlash(endpoint);
            }
            String dbAuthType = text(row.get("auth_type"));
            if ("BASIC".equalsIgnoreCase(dbAuthType)) {
                String dbUser = text(row.get("auth_username"));
                String dbCipher = text(row.get("auth_secret_cipher"));
                if (hasText(dbUser) && hasText(dbCipher)) {
                    authType = "BASIC";
                    username = dbUser;
                    secret = secrets.decrypt(dbCipher);
                    header = null;
                }
            } else if ("TOKEN".equalsIgnoreCase(dbAuthType)) {
                String dbCipher = text(row.get("auth_secret_cipher"));
                if (hasText(dbCipher)) {
                    authType = "TOKEN";
                    username = null;
                    secret = secrets.decrypt(dbCipher);
                    header = text(row.get("auth_header"));
                }
            }
        }

        return new Target(baseUrl, authType, username, secret, header);
    }

    private static boolean hasText(String value) {
        return value != null && !value.isBlank();
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String str = String.valueOf(value).trim();
        return str.isEmpty() ? null : str;
    }

    private static String trimTrailingSlash(String value) {
        if (value == null || value.isBlank()) {
            return "http://127.0.0.1:8081";
        }
        String trimmed = value.trim();
        return trimmed.endsWith("/") ? trimmed.substring(0, trimmed.length() - 1) : trimmed;
    }
}
