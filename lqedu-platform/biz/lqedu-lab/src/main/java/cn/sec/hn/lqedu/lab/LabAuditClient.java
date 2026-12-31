package cn.sec.hn.lqedu.lab;

import cn.sec.hn.lqedu.common.tracing.TracePropagationInterceptor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.MediaType;
import org.springframework.stereotype.Component;
import org.springframework.web.client.RestClient;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.UUID;

/**
 * 实验域审计上报客户端：向 lqedu-audit 写入实验启停/提交/评测事件并透传 W3C traceparent（ACR-31）。
 *
 * <p>审计上报为旁路尽力交付，审计服务暂不可达时仅记调试日志，绝不阻断学生实验主流程。</p>
 */
public interface LabAuditClient {

    void recordEvent(UUID actorUserId, String action, String target, String detail);
}

@Component
class HttpLabAuditClient implements LabAuditClient {

    private static final Logger log = LoggerFactory.getLogger(HttpLabAuditClient.class);

    private final boolean enabled;
    private final RestClient client;

    HttpLabAuditClient(
            @Value("${lqedu.lab.audit-enabled:true}") boolean enabled,
            @Value("${lqedu.lab.audit-url:http://127.0.0.1:8084}") String auditUrl) {
        this.enabled = enabled;
        this.client = RestClient.builder()
                .baseUrl(auditUrl)
                .requestInterceptor(TracePropagationInterceptor.INSTANCE)
                .build();
    }

    @Override
    public void recordEvent(UUID actorUserId, String action, String target, String detail) {
        if (!enabled) {
            return;
        }
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("eventType", "OPERATION");
        body.put("action", action);
        body.put("target", target);
        body.put("statusCode", 200);
        body.put("success", true);
        body.put("detail", detail);
        try {
            RestClient.RequestBodySpec spec = client.post()
                    .uri("/api/admin/audit/events")
                    .contentType(MediaType.APPLICATION_JSON);
            if (actorUserId != null) {
                spec = spec.header("X-LQEDU-Actor-User-Id", actorUserId.toString());
            }
            spec.header("X-LQEDU-Actor-Role", "STUDENT")
                    .body(body)
                    .retrieve()
                    .toBodilessEntity();
        } catch (RuntimeException error) {
            log.debug("实验审计旁路上报跳过（{}）：{}", action, error.getMessage());
        }
    }
}
