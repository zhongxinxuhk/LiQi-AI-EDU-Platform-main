package cn.sec.hn.lqedu.audit;

import java.util.List;

public record AuditLogPageResponse(
        List<AuditLogResponse> items,
        long total,
        int page,
        int pageSize
) {
}
