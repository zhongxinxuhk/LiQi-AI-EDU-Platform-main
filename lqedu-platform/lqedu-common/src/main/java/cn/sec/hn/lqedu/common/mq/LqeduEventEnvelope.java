package cn.sec.hn.lqedu.common.mq;

import cn.sec.hn.lqedu.common.tracing.TraceContext;

import java.time.Instant;
import java.util.Map;
import java.util.UUID;

/**
 * 全平台统一异步消息事件信封（LQEDU-STD-MW-001）：
 * 强制携带 eventId（消费幂等主键）与 W3C traceparent（跨 MQ 分布式链路追踪）。
 */
public record LqeduEventEnvelope(
        String eventId,
        String eventType,
        String schemaVersion,
        String sourceService,
        String organizationId,
        String traceparent,
        String occurredAt,
        Map<String, Object> payload
) {
    public static LqeduEventEnvelope of(
            String eventType,
            String sourceService,
            String organizationId,
            Map<String, Object> payload
    ) {
        return new LqeduEventEnvelope(
                UUID.randomUUID().toString(),
                eventType,
                "1.0",
                sourceService == null ? "lqedu-service" : sourceService,
                organizationId,
                TraceContext.currentTraceparent(),
                Instant.now().toString(),
                payload == null ? Map.of() : payload
        );
    }
}
