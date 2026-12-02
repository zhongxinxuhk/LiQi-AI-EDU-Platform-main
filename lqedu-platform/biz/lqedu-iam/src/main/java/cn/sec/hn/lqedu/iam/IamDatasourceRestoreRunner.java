package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.iam.IamDatasourceProvisioner.Assignment;
import cn.sec.hn.lqedu.iam.IamDatasourceProvisioner.Node;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.core.ParameterizedTypeReference;
import org.springframework.http.client.SimpleClientHttpRequestFactory;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.time.Duration;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;

/**
 * IAM 启动时从控制台拉取当前 IAM 主备分配并恢复运行期路由。
 *
 * <p>控制台是分配主数据；这里只读取已保存的绑定，不重复建表或迁移。控制台暂不可用、
 * 尚未分配或返回异常时保留 {@code LQEDU_DB_URL} 启动库，避免 IAM 因依赖不可用而无法启动。</p>
 */
@Component
public class IamDatasourceRestoreRunner implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(IamDatasourceRestoreRunner.class);
    private static final int ATTEMPTS = 3;

    private final IamDatasourceProvisioner provisioner;
    private final RestClient restClient;
    private final String baseUrl;
    private final String internalToken;
    private final boolean enabled;

    public IamDatasourceRestoreRunner(
            IamDatasourceProvisioner provisioner,
            @Value("${lqedu.console.base-url:http://127.0.0.1:8099}") String baseUrl,
            @Value("${lqedu.console.internal-token:}") String internalToken,
            @Value("${lqedu.console.restore-on-startup:true}") boolean enabled) {
        this.provisioner = provisioner;
        SimpleClientHttpRequestFactory requestFactory = new SimpleClientHttpRequestFactory();
        requestFactory.setConnectTimeout(Duration.ofSeconds(1));
        requestFactory.setReadTimeout(Duration.ofSeconds(3));
        this.restClient = RestClient.builder().requestFactory(requestFactory).build();
        this.baseUrl = baseUrl.endsWith("/") ? baseUrl.substring(0, baseUrl.length() - 1) : baseUrl;
        this.internalToken = internalToken;
        this.enabled = enabled;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!enabled) {
            log.info("IAM 启动数据源恢复已关闭（lqedu.console.restore-on-startup=false）");
            return;
        }
        if (internalToken == null || internalToken.isBlank()) {
            log.warn("IAM 未配置内部令牌，跳过启动数据源恢复");
            return;
        }
        Map<String, Object> body = fetchAssignment();
        if (body == null) {
            log.warn("控制台未返回 IAM 数据源分配，保留启动默认库");
            return;
        }
        try {
            Assignment assignment = parse(body);
            if (assignment.datasources().isEmpty()) {
                log.info("控制台未分配 IAM 主备数据源，保留启动默认库");
                return;
            }
            Map<String, Object> result = provisioner.restore(assignment);
            Map<?, ?> runtime = result.get("runtime") instanceof Map<?, ?> value ? value : Map.of();
            Map<?, ?> status = runtime.get("status") instanceof Map<?, ?> value ? value : Map.of();
            log.info("IAM 启动数据源恢复完成：{}，activeRole={}",
                    result.get("message"), status.get("activeRole"));
        } catch (RuntimeException exception) {
            log.warn("IAM 启动数据源恢复失败，保留启动默认库：{}", exception.getMessage());
        }
    }

    private Map<String, Object> fetchAssignment() {
        RuntimeException last = null;
        for (int attempt = 1; attempt <= ATTEMPTS; attempt++) {
            try {
                Map<String, Object> body = restClient.get()
                        .uri(baseUrl + "/api/internal/services/iam/datasources")
                        .header("X-LQEdu-Internal-Token", internalToken)
                        .retrieve()
                        .body(new ParameterizedTypeReference<Map<String, Object>>() {
                        });
                if (body != null) {
                    return body;
                }
            } catch (RuntimeException exception) {
                last = exception;
                log.debug("拉取 IAM 数据源分配第 {} 次失败：{}", attempt, exception.getMessage());
            }
            if (attempt < ATTEMPTS) {
                sleep();
            }
        }
        if (last != null) {
            log.warn("控制台数据源分配不可用：{}", rootMessage(last));
        }
        return null;
    }

    private Assignment parse(Map<String, Object> body) {
        String serviceCode = text(body.get("serviceCode"), "iam");
        String schemaName = text(body.get("schemaName"), "public");
        List<Node> nodes = new ArrayList<>();
        Object raw = body.get("datasources");
        if (raw instanceof List<?> list) {
            for (Object item : list) {
                if (!(item instanceof Map<?, ?> row)) {
                    continue;
                }
                nodes.add(new Node(
                        text(row.get("id"), null),
                        text(row.get("role"), null),
                        text(row.get("engine"), null),
                        text(row.get("host"), null),
                        integer(row.get("port")),
                        text(row.get("databaseName"), null),
                        text(row.get("username"), null),
                        text(row.get("password"), ""),
                        text(row.get("schemaName"), schemaName)));
            }
        }
        return new Assignment(serviceCode, schemaName, nodes, List.of());
    }

    private String text(Object value, String fallback) {
        return value == null || String.valueOf(value).isBlank() ? fallback : String.valueOf(value);
    }

    private Integer integer(Object value) {
        if (value instanceof Number number) {
            return number.intValue();
        }
        if (value == null || String.valueOf(value).isBlank()) {
            return null;
        }
        return Integer.parseInt(String.valueOf(value));
    }

    private String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        return current.getMessage() == null ? current.getClass().getSimpleName() : current.getMessage();
    }

    private void sleep() {
        try {
            Thread.sleep(750);
        } catch (InterruptedException exception) {
            Thread.currentThread().interrupt();
        }
    }
}