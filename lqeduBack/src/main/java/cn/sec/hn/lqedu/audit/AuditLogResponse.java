package cn.sec.hn.lqedu.audit;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AuditLogResponse(
        UUID id,
        AuditEventType eventType,
        UUID actorUserId,
        String actorRole,
        String actorName,
        String action,
        String target,
        String method,
        String path,
        Integer statusCode,
        boolean success,
        String ipAddress,
        String userAgent,
        String detail,
        OffsetDateTime createdAt
) {
}
