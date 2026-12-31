package cn.sec.hn.lqedu.console.service;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import org.springframework.web.client.ResourceAccessException;
import org.springframework.web.client.RestClient;
import org.springframework.web.client.RestClientException;
import org.springframework.web.client.RestClientResponseException;

import java.time.Duration;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;

/**
 * 服务项的数据源分配与运行期注册。
 *
 * <p>控制台是注册主数据：一个服务最多一个主库、一个备库；保存后异步把
 * 连接信息推送到目标服务，由目标服务建 schema/表并做一次读写自检。</p>
 */
@Service
public class ServiceDatasourceService {

    public record AssignmentRequest(List<AssignmentItem> datasources) {
    }

    public record AssignmentItem(String datasourceId, String role) {
    }

    private static final Logger log = LoggerFactory.getLogger(ServiceDatasourceService.class);
    private static final ObjectMapper JSON = new ObjectMapper();
    private static final List<String> ENGINES = List.of("POSTGRESQL", "KINGBASE");
    private static final List<String> ROLES = List.of("PRIMARY", "STANDBY");
    private static final int MAX_NOTE = 480;

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final AuditService audit;
    private final ServiceDatasourceClient client;
    private final ExecutorService executor = Executors.newFixedThreadPool(2, runnable -> {
        Thread thread = new Thread(runnable, "lqedu-ds-sync-worker");
        thread.setDaemon(true);
        return thread;
    });

    public ServiceDatasourceService(JdbcTemplate jdbc, SecretCodec secrets, AuditService audit,
                                    ServiceDatasourceClient client) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.audit = audit;
        this.client = client;
    }

    @PreDestroy
    void shutdownExecutor() {
        executor.shutdownNow();
    }

    public Map<String, Object> get(String serviceCode) {
        requireService(serviceCode);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("service_code", serviceCode);
        result.put("schema_name", schemaName(serviceCode));
        result.put("assignments", assignments(serviceCode));
        result.put("available", availableDatasources());
        return result;
    }

    /**
     * 供 IAM 启动时恢复运行期路由使用的只读快照。包含连接凭据，只能由内部接口返回。
     */
    public Map<String, Object> runtimeAssignment(String serviceCode) {
        requireIam(serviceCode);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("serviceCode", serviceCode);
        result.put("schemaName", schemaName(serviceCode));
        result.put("datasources", nodes(serviceCode));
        return result;
    }

    public Map<String, Object> selfCheck(String serviceCode) {
        requireIam(serviceCode);
        long start = System.nanoTime();
        try {
            Map<String, Object> response = client.selfCheck();
            if (response == null || response.isEmpty()) {
                return failedSelfCheck(start, "IAM 服务未返回自检结果（" + client.adminUrl() + "）");
            }
            return response;
        } catch (RestClientResponseException exception) {
            String detail = describeHttpError(exception);
            log.warn("IAM datasource self-check failed ({}): {}", client.adminUrl(), detail);
            return failedSelfCheck(start, detail);
        } catch (ResourceAccessException exception) {
            String detail = describeConnectionError(exception);
            log.warn("IAM datasource self-check unreachable ({}): {}", client.adminUrl(), detail);
            return failedSelfCheck(start, detail);
        } catch (RestClientException exception) {
            String detail = "调用 IAM 服务自检失败（" + client.adminUrl() + "）：" + rootMessage(exception);
            log.warn("IAM datasource self-check error ({}): {}", client.adminUrl(), detail);
            return failedSelfCheck(start, detail);
        }
    }

    public Map<String, Object> runtime(String serviceCode) {
        requireIam(serviceCode);
        try {
            return client.runtime();
        } catch (RestClientResponseException exception) {
            String detail = describeHttpError(exception);
            log.warn("IAM datasource runtime query failed ({}): {}", client.adminUrl(), detail);
            throw new ApiException(HttpStatus.BAD_GATEWAY, detail);
        } catch (ResourceAccessException exception) {
            String detail = describeConnectionError(exception);
            log.warn("IAM datasource runtime query unreachable ({}): {}", client.adminUrl(), detail);
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, detail);
        } catch (RestClientException exception) {
            String detail = "获取 IAM 运行期数据源状态失败（" + client.adminUrl() + "）：" + rootMessage(exception);
            log.warn("IAM datasource runtime query error ({}): {}", client.adminUrl(), detail);
            throw new ApiException(HttpStatus.BAD_GATEWAY, detail);
        }
    }

    private Map<String, Object> failedSelfCheck(long startNanos, String message) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("ok", false);
        result.put("latencyMs", (System.nanoTime() - startNanos) / 1_000_000);
        result.put("message", message);
        return result;
    }

    private String describeConnectionError(ResourceAccessException exception) {
        return "无法连接 IAM 服务（" + client.adminUrl() + "）：" + rootMessage(exception)
                + "，请确认 lqedu-iam 已启动且 lqedu.iam.admin-url 配置正确";
    }

    private String describeHttpError(RestClientResponseException exception) {
        int code = exception.getStatusCode().value();
        if (code == 401 || code == 403) {
            return "IAM 管理接口认证失败（HTTP " + code + "，" + client.adminUrl()
                    + "），请检查 lqedu.iam.admin-username / admin-password 配置";
        }
        String body = exception.getResponseBodyAsString();
        String detail = body != null && !body.isBlank() ? truncate(body.trim()) : exception.getStatusText();
        return "IAM 服务返回异常（HTTP " + code + "，" + client.adminUrl() + "）：" + detail;
    }

    private void requireIam(String serviceCode) {
        requireService(serviceCode);
        if (!"iam".equals(serviceCode)) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "当前仅 IAM 服务已接入数据源注册/运行期自检端点");
        }
    }

    public List<Map<String, Object>> summary(String serviceCode) {
        return jdbc.queryForList("""
                SELECT b.id, b.datasource_id, b.role, b.schema_name, b.sync_state, b.sync_note,
                       b.registered_at, d.name AS datasource_name, d.engine, d.host, d.port,
                       d.database_name, d.state AS datasource_state
                  FROM sys_datasource_binding b
                  JOIN sys_datasource d ON d.id = b.datasource_id
                 WHERE b.service_code = ? AND b.enabled = 1
                 ORDER BY CASE b.role WHEN 'PRIMARY' THEN 0 ELSE 1 END, b.created_at
                """, serviceCode);
    }

    @Transactional
    public Map<String, Object> save(String serviceCode, AssignmentRequest request,
                                    HttpServletRequest http) {
        requireIam(serviceCode);
        List<AssignmentItem> items = request == null || request.datasources() == null
                ? List.of() : request.datasources();
        if (items.size() > 2) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "一个服务最多绑定两个数据源");
        }
        Map<String, String> roles = new LinkedHashMap<>();
        for (AssignmentItem item : items) {
            if (item == null || item.datasourceId() == null || item.datasourceId().isBlank()) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "数据源 ID 不能为空");
            }
            String role = item.role() == null ? "" : item.role().toUpperCase(Locale.ROOT);
            if (!ROLES.contains(role)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "数据源角色必须是 PRIMARY 或 STANDBY");
            }
            if (roles.containsValue(role)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "主库和备库不能重复选择");
            }
            if (roles.containsKey(item.datasourceId())) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "不能重复选择同一个数据源");
            }
            roles.put(item.datasourceId(), role);
        }
        if (!items.isEmpty() && !roles.containsValue("PRIMARY")) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "至少需要一个主数据源");
        }

        for (AssignmentItem item : items) {
            Map<String, Object> datasource = datasource(item.datasourceId());
            String engine = String.valueOf(datasource.get("engine"));
            if (!ENGINES.contains(engine)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "IAM 数据源仅支持 PostgreSQL 或 KingbaseES");
            }
            if (!"ACTIVE".equals(String.valueOf(datasource.get("state")))) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "数据源必须先启用后才能分配给服务");
            }
        }

        List<Map<String, Object>> before = assignments(serviceCode);
        jdbc.update("""
                UPDATE sys_datasource_binding
                   SET enabled = 0, sync_state = 'PENDING', sync_note = '已被新的分配替换',
                       updated_at = datetime('now'), version = version + 1
                 WHERE service_code = ? AND enabled = 1
                """, serviceCode);
        for (AssignmentItem item : items) {
            String role = roles.get(item.datasourceId());
            int reused = jdbc.update("""
                    UPDATE sys_datasource_binding
                       SET role = ?, schema_name = ?, read_write_split = ?, enabled = 1,
                           sync_state = 'PENDING', sync_note = '等待注册', registered_at = NULL,
                           updated_at = datetime('now'), version = version + 1
                     WHERE service_code = ? AND datasource_id = ?
                    """, role, schemaName(serviceCode),
                    "STANDBY".equals(role) || items.size() > 1 ? 1 : 0,
                    serviceCode, item.datasourceId());
            if (reused == 0) {
                jdbc.update("""
                        INSERT INTO sys_datasource_binding(
                            id, datasource_id, service_code, schema_name, read_write_split,
                            created_at, role, enabled, sync_state, sync_note, updated_at, version)
                        VALUES (?, ?, ?, ?, ?, datetime('now'), ?, 1, 'PENDING', '等待注册', datetime('now'), 0)
                        """, UUID.randomUUID().toString(), item.datasourceId(), serviceCode,
                        schemaName(serviceCode), "STANDBY".equals(role) || items.size() > 1 ? 1 : 0,
                        role);
            }
        }
        Map<String, Object> after = get(serviceCode);
        audit.record(http, "SERVICE_DATASOURCE_ASSIGN", "SERVICE", serviceCode, before, after);

        String taskId = createTask(serviceCode, before);
        Runnable work = items.isEmpty()
                ? () -> resetRuntime(taskId, serviceCode)
                : () -> provision(taskId, serviceCode, before);
        if (org.springframework.transaction.support.TransactionSynchronizationManager.isSynchronizationActive()) {
            org.springframework.transaction.support.TransactionSynchronizationManager.registerSynchronization(
                    new org.springframework.transaction.support.TransactionSynchronization() {
                        @Override
                        public void afterCommit() {
                            executor.submit(work);
                        }
                    });
        } else {
            executor.submit(work);
        }
        return after;
    }

    private void resetRuntime(String taskId, String serviceCode) {
        updateTask(taskId, "RUNNING", 30, "正在解除 IAM 运行期数据源", null);
        try {
            Map<String, Object> result = client.reset();
            String message = result == null ? "IAM 已恢复默认数据源"
                    : String.valueOf(result.getOrDefault("message", "IAM 已恢复默认数据源"));
            updateTask(taskId, "SUCCEEDED", 100, message, null);
        } catch (Exception exception) {
            updateTask(taskId, "FAILED", 100, "解除运行期数据源失败", truncate(rootMessage(exception)));
        }
    }

    private void provision(String taskId, String serviceCode, List<Map<String, Object>> before) {
        updateTask(taskId, "RUNNING", 10, "正在连接主备数据源", null);
        jdbc.update("""
                UPDATE sys_datasource_binding
                   SET sync_state = 'SYNCING', sync_note = '正在注册', updated_at = datetime('now'),
                       version = version + 1
                 WHERE service_code = ? AND enabled = 1
                """, serviceCode);
        try {
            List<Map<String, Object>> nodes = nodes(serviceCode);
            if (nodes.isEmpty()) {
                updateTask(taskId, "SUCCEEDED", 100, "已清空服务数据源", null);
                return;
            }
            Map<String, Object> payload = new LinkedHashMap<>();
            payload.put("serviceCode", serviceCode);
            payload.put("schemaName", schemaName(serviceCode));
            payload.put("datasources", nodes);
            List<Map<String, Object>> migrationSources = migrationSources(before, nodes);
            if (!migrationSources.isEmpty()) {
                payload.put("migrationSources", migrationSources);
            }
            ServiceDatasourceClient.Result result = client.register(payload);
            if (!result.ok()) {
                throw new IllegalStateException(result.message());
            }
            updateTask(taskId, "SUCCEEDED", 100,
                    migrationSources.isEmpty()
                            ? "已完成 " + nodes.size() + " 个数据源的建表、自检与运行期切换"
                            : "已完成 " + nodes.size() + " 个数据源的建表、自检、旧主库迁移与运行期切换", null);
            markBindings(serviceCode, result.nodes());
        } catch (Exception exception) {
            String note = truncate(rootMessage(exception));
            updateTask(taskId, "FAILED", 100, "数据源注册失败：" + note, note);
            markFailed(serviceCode, note);
        }
    }

    private List<Map<String, Object>> migrationSources(List<Map<String, Object>> before,
                                                       List<Map<String, Object>> targets) {
        if (before == null || before.isEmpty()) {
            return List.of();
        }
        String targetPrimaryId = null;
        for (Map<String, Object> target : targets) {
            if ("PRIMARY".equals(String.valueOf(target.get("role")))) {
                targetPrimaryId = String.valueOf(target.get("id"));
            }
        }
        // 主库是权威数据源；旧备库不作为迁移来源，避免把过期数据覆盖到新主库。
        List<Map<String, Object>> ordered = new ArrayList<>(before);
        ordered.sort((left, right) -> {
            boolean leftPrimary = "PRIMARY".equals(String.valueOf(left.get("role")));
            boolean rightPrimary = "PRIMARY".equals(String.valueOf(right.get("role")));
            return leftPrimary == rightPrimary ? 0 : (leftPrimary ? -1 : 1);
        });
        for (Map<String, Object> old : ordered) {
            String id = String.valueOf(old.get("datasource_id"));
            // 只有旧主库是权威来源；旧主库如果仍是新主库，则无需复制。
            if (!"PRIMARY".equals(String.valueOf(old.get("role"))) || id.equals(targetPrimaryId)) {
                continue;
            }
            List<Map<String, Object>> rows = jdbc.queryForList("""
                    SELECT id, engine, host, port, database_name, username, password_cipher
                      FROM sys_datasource WHERE id = ?
                    """, id);
            if (rows.isEmpty()) {
                continue;
            }
            Map<String, Object> datasource = rows.get(0);
            Map<String, Object> source = new LinkedHashMap<>();
            source.put("id", id);
            source.put("role", String.valueOf(old.get("role")));
            source.put("engine", String.valueOf(datasource.get("engine")));
            source.put("host", datasource.get("host"));
            source.put("port", datasource.get("port"));
            source.put("databaseName", datasource.get("database_name"));
            source.put("username", datasource.get("username"));
            String cipher = (String) datasource.get("password_cipher");
            source.put("password", cipher == null ? "" : secrets.decrypt(cipher));
            source.put("schemaName", String.valueOf(old.get("schema_name")));
            return List.of(source);
        }
        return List.of();
    }
    private void markBindings(String serviceCode, List<ServiceDatasourceClient.NodeResult> results) {
        Map<String, ServiceDatasourceClient.NodeResult> byId = new LinkedHashMap<>();
        for (ServiceDatasourceClient.NodeResult result : results) {
            byId.put(result.id(), result);
        }
        for (Map<String, Object> binding : jdbc.queryForList("""
                SELECT id, datasource_id FROM sys_datasource_binding
                 WHERE service_code = ? AND enabled = 1
                """, serviceCode)) {
            String datasourceId = String.valueOf(binding.get("datasource_id"));
            ServiceDatasourceClient.NodeResult result = byId.get(datasourceId);
            if (result == null) {
                continue;
            }
            jdbc.update("""
                    UPDATE sys_datasource_binding
                       SET sync_state = ?, sync_note = ?, registered_at = datetime('now'),
                           updated_at = datetime('now'), version = version + 1
                     WHERE id = ?
                    """, result.ok() ? "SYNCED" : "FAILED", truncate(result.message()),
                    binding.get("id"));
        }
    }

    private void markFailed(String serviceCode, String note) {
        jdbc.update("""
                UPDATE sys_datasource_binding
                   SET sync_state = 'FAILED', sync_note = ?, updated_at = datetime('now'),
                       version = version + 1
                 WHERE service_code = ? AND enabled = 1
                """, truncate(note), serviceCode);
    }

    private List<Map<String, Object>> nodes(String serviceCode) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT b.datasource_id, b.role, b.schema_name, d.engine, d.host, d.port,
                       d.database_name, d.username, d.password_cipher
                  FROM sys_datasource_binding b
                  JOIN sys_datasource d ON d.id = b.datasource_id
                 WHERE b.service_code = ? AND b.enabled = 1
                 ORDER BY CASE b.role WHEN 'PRIMARY' THEN 0 ELSE 1 END
                """, serviceCode);
        List<Map<String, Object>> nodes = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            Map<String, Object> node = new LinkedHashMap<>();
            node.put("id", row.get("datasource_id"));
            node.put("role", row.get("role"));
            node.put("engine", row.get("engine"));
            node.put("host", row.get("host"));
            node.put("port", row.get("port"));
            node.put("databaseName", row.get("database_name"));
            node.put("username", row.get("username"));
            Object cipher = row.get("password_cipher");
            node.put("password", cipher == null ? null : secrets.decrypt(String.valueOf(cipher)));
            node.put("schemaName", row.get("schema_name"));
            nodes.add(node);
        }
        return nodes;
    }

    private List<Map<String, Object>> assignments(String serviceCode) {
        List<Map<String, Object>> rows = summary(serviceCode);
        for (Map<String, Object> row : rows) {
            row.put("has_password", row.get("datasource_id") != null);
        }
        return rows;
    }

    private List<Map<String, Object>> availableDatasources() {
        return jdbc.queryForList("""
                SELECT id, name, engine, state, host, port, database_name
                  FROM sys_datasource
                 WHERE engine IN ('POSTGRESQL','KINGBASE') AND state = 'ACTIVE'
                 ORDER BY name
                """);
    }

    private Map<String, Object> datasource(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, engine, state, host, port, database_name
                  FROM sys_datasource WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在：" + id);
        }
        return rows.get(0);
    }

    private void requireService(String serviceCode) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_service WHERE code = ?", Integer.class, serviceCode);
        if (count == null || count == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不在平台目录中");
        }
    }

    private String schemaName(String serviceCode) {
        // IAM 的运行时表在 public schema；其他服务使用独立 schema，避免与平台表混用。
        return "iam".equals(serviceCode)
                ? "public"
                : "lqedu_" + serviceCode.replaceAll("[^a-zA-Z0-9_]", "_");
    }

    private String createTask(String serviceCode, List<Map<String, Object>> before) {
        String taskId = UUID.randomUUID().toString();
        String payload;
        try {
            payload = JSON.writeValueAsString(Map.of(
                    "serviceCode", serviceCode, "previous", before));
        } catch (Exception ignored) {
            payload = "{\"serviceCode\":\"" + serviceCode + "\"}";
        }
        jdbc.update("""
                INSERT INTO sys_task(id, queue_code, type, title, state, payload_json,
                                     progress_current, progress_total, scheduled_at,
                                     created_by, created_at, updated_at)
                VALUES (?, 'probe', 'SERVICE_DATASOURCE_PROVISION', ?, 'QUEUED', ?,
                        0, 100, datetime('now'), 'console', datetime('now'), datetime('now'))
                """, taskId, "服务数据源注册 · " + serviceCode, payload);
        return taskId;
    }

    private void updateTask(String id, String state, int progress, String message, String error) {
        jdbc.update("""
                UPDATE sys_task
                   SET state = ?, progress_current = ?, message = ?, error_detail = ?,
                       started_at = CASE WHEN started_at IS NULL THEN datetime('now') ELSE started_at END,
                       finished_at = CASE WHEN ? IN ('SUCCEEDED','FAILED') THEN datetime('now') ELSE finished_at END,
                       updated_at = datetime('now')
                 WHERE id = ?
                """, state, progress, message, error, state, id);
    }

    private String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private String truncate(String value) {
        return value == null || value.length() <= MAX_NOTE ? value : value.substring(0, MAX_NOTE);
    }

    /**
     * 推送客户端单独拆出，便于测试时替换 IAM 地址/认证；运行期优先从「服务项」动态解析凭据。
     */
    @Service
    public static class ServiceDatasourceClient {
        public record NodeResult(String id, boolean ok, String message) {
        }

        public record Result(boolean ok, String message, List<NodeResult> nodes) {
        }

        private final RestClient restClient;
        private final ServiceCredentialResolver credentials;
        private final String fallbackUrl;
        private final String fallbackUsername;
        private final String fallbackPassword;

        @org.springframework.beans.factory.annotation.Autowired
        public ServiceDatasourceClient(
                ServiceCredentialResolver credentials,
                @Value("${lqedu.iam.admin-url:http://127.0.0.1:8081}") String adminUrl,
                @Value("${lqedu.iam.admin-username:${LQEDU_IAM_ADMIN_USERNAME:admin}}") String username,
                @Value("${lqedu.iam.admin-password:${LQEDU_IAM_ADMIN_PASSWORD:admin}}") String password) {
            this.restClient = RestClient.builder()
                    .requestFactory(new org.springframework.http.client.SimpleClientHttpRequestFactory() {{
                        setConnectTimeout(Duration.ofSeconds(2));
                        setReadTimeout(Duration.ofSeconds(15));
                    }})
                    .build();
            this.credentials = credentials;
            this.fallbackUrl = (adminUrl == null || adminUrl.isBlank())
                    ? "http://127.0.0.1:8081"
                    : (adminUrl.endsWith("/") ? adminUrl.substring(0, adminUrl.length() - 1) : adminUrl);
            this.fallbackUsername = username;
            this.fallbackPassword = password;
        }

        public ServiceDatasourceClient(String adminUrl, String username, String password) {
            this(null, adminUrl, username, password);
        }

        private ServiceCredentialResolver.Target target() {
            if (credentials != null) {
                return credentials.resolve("iam", fallbackUrl, fallbackUsername, fallbackPassword);
            }
            String authType = (fallbackUsername != null && !fallbackUsername.isBlank()
                    && fallbackPassword != null && !fallbackPassword.isBlank()) ? "BASIC" : "NONE";
            return new ServiceCredentialResolver.Target(fallbackUrl, authType, fallbackUsername, fallbackPassword, null);
        }

        public String adminUrl() {
            return target().baseUrl();
        }

        public Map<String, Object> selfCheck() {
            return post("/api/admin/iam/datasources/self-check");
        }

        public Map<String, Object> runtime() {
            return get("/api/admin/iam/datasources/runtime");
        }

        public Map<String, Object> reset() {
            ServiceCredentialResolver.Target resolved = target();
            Map<String, Object> response = restClient.delete()
                    .uri(resolved.baseUrl() + "/api/admin/iam/datasources")
                    .headers(resolved::applyAuth)
                    .retrieve()
                    .body(new org.springframework.core.ParameterizedTypeReference<>() {
                    });
            return response == null ? Map.of() : response;
        }

        private Map<String, Object> post(String path) {
            ServiceCredentialResolver.Target resolved = target();
            Map<String, Object> response = restClient.post()
                    .uri(resolved.baseUrl() + path)
                    .headers(resolved::applyAuth)
                    .retrieve()
                    .body(new org.springframework.core.ParameterizedTypeReference<>() {
                    });
            return response == null ? Map.of() : response;
        }

        private Map<String, Object> get(String path) {
            ServiceCredentialResolver.Target resolved = target();
            Map<String, Object> response = restClient.get()
                    .uri(resolved.baseUrl() + path)
                    .headers(resolved::applyAuth)
                    .retrieve()
                    .body(new org.springframework.core.ParameterizedTypeReference<>() {
                    });
            return response == null ? Map.of() : response;
        }

        public Result register(Map<String, Object> payload) {
            ServiceCredentialResolver.Target resolved = target();
            Map<String, Object> response = restClient.put()
                    .uri(resolved.baseUrl() + "/api/admin/iam/datasources")
                    .contentType(MediaType.APPLICATION_JSON)
                    .headers(resolved::applyAuth)
                    .body(payload)
                    .retrieve()
                    .body(new org.springframework.core.ParameterizedTypeReference<>() {
                    });
            if (response == null) {
                return new Result(false, "IAM 未返回注册结果", List.of());
            }
            List<NodeResult> nodes = new ArrayList<>();
            Object rawNodes = response.get("nodes");
            if (rawNodes instanceof List<?> list) {
                for (Object item : list) {
                    if (item instanceof Map<?, ?> node) {
                        nodes.add(new NodeResult(
                                String.valueOf(node.get("id")),
                                Boolean.TRUE.equals(node.get("ok")),
                                String.valueOf(node.get("message"))));
                    }
                }
            }
            boolean ok = Boolean.TRUE.equals(response.get("ok"));
            return new Result(ok, String.valueOf(response.get("message")), nodes);
        }
    }
}