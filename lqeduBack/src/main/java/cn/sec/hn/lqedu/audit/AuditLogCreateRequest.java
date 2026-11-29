package cn.sec.hn.lqedu.audit;

public record AuditLogCreateRequest(
        AuditEventType eventType,
        String action,
        String target,
        Integer statusCode,
        Boolean success,
        String detail
) {
}
