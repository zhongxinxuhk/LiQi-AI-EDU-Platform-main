package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.docker.DockerServiceDiscoveryService;
import cn.sec.hn.lqedu.console.registry.ServiceDirectory;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import cn.sec.hn.lqedu.console.service.ServiceCatalog;
import cn.sec.hn.lqedu.console.service.ServiceCredentialResolver;
import cn.sec.hn.lqedu.console.service.ServiceProbeClient;
import cn.sec.hn.lqedu.console.task.TaskService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/services")
public class ServiceController {

    public record ServiceUpdateRequest(
            String host,
            String authType,
            String authUsername,
            String authSecret,
            String authHeader,
            Boolean autoDiscovery) {
    }

    private final JdbcTemplate jdbc;
    private final ServiceProbeClient probes;
    private final ServiceDirectory directory;
    private final TaskService tasks;
    private final AuditService audit;
    private final SecretCodec secrets;
    private final DockerServiceDiscoveryService dockerDiscovery;

    public ServiceController(JdbcTemplate jdbc, ServiceProbeClient probes,
                             ServiceDirectory directory, TaskService tasks,
                             AuditService audit, SecretCodec secrets) {
        this(jdbc, probes, directory, tasks, audit, secrets, null);
    }

    @Autowired
    public ServiceController(JdbcTemplate jdbc, ServiceProbeClient probes,
                             ServiceDirectory directory, TaskService tasks,
                             AuditService audit, SecretCodec secrets,
                             DockerServiceDiscoveryService dockerDiscovery) {
        this.jdbc = jdbc;
        this.probes = probes;
        this.directory = directory;
        this.tasks = tasks;
        this.audit = audit;
        this.secrets = secrets;
        this.dockerDiscovery = dockerDiscovery;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return directory.list();
    }

    @PostMapping("/sync-docker")
    public Map<String, Object> syncFromDocker(HttpServletRequest http) {
        if (dockerDiscovery == null) {
            return Map.of("connected", false, "syncedServices", 0, "syncedInstances", 0);
        }
        Map<String, Object> res = dockerDiscovery.syncFromContainers();
        audit.record(http, "SERVICE_DOCKER_SYNC", "SERVICE", "all", null, res);
        return res;
    }

    @PutMapping("/{code}")
    public Map<String, Object> update(@PathVariable String code, @RequestBody ServiceUpdateRequest request,
                                      HttpServletRequest http) {
        ServiceCatalog.Entry entry = requireCatalog(code);
        Map<String, Object> existingRow = directory.findRow(code);
        if (existingRow == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        Map<String, Object> before = directory.view(existingRow);

        if (Boolean.TRUE.equals(request == null ? null : request.autoDiscovery())) {
            jdbc.update("""
                    UPDATE sys_service
                       SET address_source = 'AUTO', updated_at = datetime('now'), version = version + 1
                     WHERE code = ?
                    """, code);
            if (dockerDiscovery != null) {
                dockerDiscovery.syncFromContainersQuietly();
            }
            Map<String, Object> after = directory.getByCode(code);
            audit.record(http, "SERVICE_AUTO_DISCOVERY_RESTORE", "SERVICE", code, before, after);
            return after;
        }

        String host = normalizeHost(request == null ? null : request.host());
        String endpoint = probes.baseUrl(entry, host);
        String healthUrl = probes.compose(entry, host);

        String authType = normalizeAuthType(request == null ? null : request.authType(),
                existingRow.get("auth_type"));
        String existingCipher = text(existingRow.get("auth_secret_cipher"));
        String authUsername = null;
        String authSecretCipher = null;
        String authHeader = null;

        if ("BASIC".equals(authType)) {
            authUsername = text(request == null ? null : request.authUsername());
            if (authUsername == null) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "Basic 认证必须填写通信用户名");
            }
            String rawSecret = text(request == null ? null : request.authSecret());
            if (rawSecret != null) {
                authSecretCipher = secrets.encrypt(rawSecret);
            } else if (existingCipher != null) {
                authSecretCipher = existingCipher;
            } else {
                throw new ApiException(HttpStatus.BAD_REQUEST, "首次启用 Basic 认证请填写通信密码");
            }
        } else if ("TOKEN".equals(authType)) {
            String rawHeader = text(request == null ? null : request.authHeader());
            authHeader = rawHeader == null ? ServiceCredentialResolver.DEFAULT_TOKEN_HEADER : rawHeader;
            if (!authHeader.matches("^[A-Za-z0-9-]+$")) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "请求头名称仅支持字母、数字与连字符");
            }
            String rawSecret = text(request == null ? null : request.authSecret());
            if (rawSecret != null) {
                authSecretCipher = secrets.encrypt(rawSecret);
            } else if (existingCipher != null) {
                authSecretCipher = existingCipher;
            } else {
                throw new ApiException(HttpStatus.BAD_REQUEST, "首次启用令牌认证请填写通信令牌");
            }
        }

        int updated = jdbc.update("""
                UPDATE sys_service
                   SET endpoint = ?, health_url = ?, enabled = 1, state = 'UNKNOWN',
                       app_version = NULL, last_checked_at = NULL, last_note = NULL,
                       auth_type = ?, auth_username = ?, auth_secret_cipher = ?, auth_header = ?,
                       address_source = 'MANUAL',
                       updated_at = datetime('now'), version = version + 1
                 WHERE code = ?
                """, endpoint, healthUrl, authType, authUsername, authSecretCipher, authHeader, code);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        jdbc.update("""
                DELETE FROM sys_service_instance
                WHERE service_id = (SELECT id FROM sys_service WHERE code = ?)
                """, code);
        tasks.createServiceProbeByCode(code);
        Map<String, Object> after = directory.getByCode(code);
        audit.record(http, "SERVICE_UPDATE", "SERVICE", code, before, after);
        return after;
    }

    @PostMapping("/{code}/test")
    public Map<String, Object> test(@PathVariable String code, @RequestBody ServiceUpdateRequest request) {
        ServiceCatalog.Entry entry = requireCatalog(code);
        String host = normalizeHost(request == null ? null : request.host());
        Map<String, Object> existingRow = directory.findRow(code);
        String existingCipher = existingRow == null ? null : text(existingRow.get("auth_secret_cipher"));
        String authType = normalizeAuthType(request == null ? null : request.authType(),
                existingRow == null ? null : existingRow.get("auth_type"));

        HttpHeaders authHeaders = new HttpHeaders();
        boolean hasAuth = false;
        if ("BASIC".equals(authType)) {
            String username = text(request == null ? null : request.authUsername());
            String rawSecret = text(request == null ? null : request.authSecret());
            String secret = rawSecret != null ? rawSecret : (existingCipher != null ? secrets.decrypt(existingCipher) : null);
            if (username != null && secret != null) {
                new ServiceCredentialResolver.Target(probes.baseUrl(entry, host), "BASIC", username, secret, null)
                        .applyAuth(authHeaders);
                hasAuth = true;
            }
        } else if ("TOKEN".equals(authType)) {
            String headerName = text(request == null ? null : request.authHeader());
            String rawSecret = text(request == null ? null : request.authSecret());
            String secret = rawSecret != null ? rawSecret : (existingCipher != null ? secrets.decrypt(existingCipher) : null);
            if (secret != null) {
                new ServiceCredentialResolver.Target(probes.baseUrl(entry, host), "TOKEN", null, secret, headerName)
                        .applyAuth(authHeaders);
                hasAuth = true;
            }
        }

        ServiceProbeClient.Result result = probes.probeUrl(probes.compose(entry, host), hasAuth ? authHeaders : null);
        // 若配置了通信凭据且目标为 IAM，顺带校验证书/凭据是否通过受保护管理接口
        if (result.ok() && hasAuth && "iam".equals(code)) {
            ServiceProbeClient.Result authCheck = probes.probeUrl(
                    probes.baseUrl(entry, host) + "/api/admin/iam/datasources/runtime", authHeaders);
            if (authCheck.statusCode() == 401 || authCheck.statusCode() == 403) {
                result = new ServiceProbeClient.Result(
                        false, authCheck.statusCode(), result.version(),
                        result.latencyMs() + authCheck.latencyMs(),
                        authCheck.message(), authCheck.endpoint());
            }
        }

        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", result.ok());
        body.put("statusCode", result.statusCode());
        body.put("version", result.version());
        body.put("latencyMs", result.latencyMs());
        body.put("message", result.message());
        body.put("endpoint", result.endpoint());
        return body;
    }

    private ServiceCatalog.Entry requireCatalog(String code) {
        return ServiceCatalog.find(code)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "服务不在平台目录中"));
    }

    private String normalizeAuthType(String requested, Object existing) {
        if (requested == null || requested.isBlank()) {
            String prev = text(existing);
            return prev == null ? "NONE" : prev.toUpperCase(Locale.ROOT);
        }
        String normalized = requested.trim().toUpperCase(Locale.ROOT);
        if (!List.of("NONE", "BASIC", "TOKEN").contains(normalized)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不支持的认证类型：" + requested);
        }
        return normalized;
    }

    private String normalizeHost(String value) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请填写主机地址");
        }
        String host = value.strip();
        if (host.matches(".*[\\s/:].*")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "只填写域名、主机名或 IPv4，不要包含协议、路径或端口");
        }
        if (!host.matches("(?i)^[a-z0-9]([a-z0-9.-]*[a-z0-9])?$")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "主机地址格式不正确");
        }
        return host;
    }

    private static String text(Object value) {
        if (value == null) {
            return null;
        }
        String str = String.valueOf(value).trim();
        return str.isEmpty() ? null : str;
    }
}
