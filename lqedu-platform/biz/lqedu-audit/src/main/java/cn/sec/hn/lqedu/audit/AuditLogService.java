package cn.sec.hn.lqedu.audit;

import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class AuditLogService {
    private final AuditLogRepository repository;

    public AuditLogService(AuditLogRepository repository) {
        this.repository = repository;
    }

    public void recordLogin(
            IdentityResponse identity,
            String action,
            boolean success,
            String detail,
            String target,
            HttpServletRequest request
    ) {
        repository.insert(
                AuditEventType.LOGIN,
                identity == null ? null : identity.userId(),
                identity == null ? null : firstRole(identity),
                identity == null ? target : identity.username(),
                action,
                target,
                request.getMethod(),
                request.getRequestURI(),
                success ? 200 : 400,
                success,
                clientIp(request),
                userAgent(request),
                clean(detail)
        );
    }

    public void recordLoginFailure(String action, String target, String detail, HttpServletRequest request) {
        repository.insert(
                AuditEventType.LOGIN,
                null,
                null,
                clean(target),
                action,
                clean(target),
                request.getMethod(),
                request.getRequestURI(),
                400,
                false,
                clientIp(request),
                userAgent(request),
                clean(detail)
        );
    }

    public void recordOperation(
            UUID actorUserId,
            String actorRole,
            String action,
            String target,
            String method,
            String path,
            int statusCode,
            String ipAddress,
            String userAgent,
            String detail
    ) {
        repository.insert(
                AuditEventType.OPERATION,
                actorUserId,
                clean(actorRole),
                null,
                clean(action) == null ? "用户操作" : clean(action),
                clean(target),
                clean(method),
                clean(path),
                statusCode,
                statusCode < 400,
                clean(ipAddress),
                clean(userAgent),
                clean(detail)
        );
    }

    public void recordManualEvent(
            AuditEventType eventType,
            UUID actorUserId,
            String actorRole,
            String action,
            String target,
            Integer statusCode,
            Boolean success,
            String detail,
            HttpServletRequest request
    ) {
        int normalizedStatus = statusCode == null ? 200 : statusCode;
        repository.insert(
                eventType == null ? AuditEventType.OPERATION : eventType,
                actorUserId,
                clean(actorRole),
                null,
                clean(action) == null ? "用户操作" : clean(action),
                clean(target),
                request.getMethod(),
                request.getRequestURI(),
                normalizedStatus,
                success == null ? normalizedStatus < 400 : success,
                clientIp(request),
                userAgent(request),
                clean(detail)
        );
    }

    public AuditLogPageResponse list(AuditEventType eventType, UUID actorUserId, String query, int page, int pageSize) {
        return list(eventType, actorUserId, null, query, page, pageSize);
    }

    public AuditLogPageResponse list(AuditEventType eventType, UUID actorUserId, UUID organizationId, String query, int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 10), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<AuditLogResponse> items = (organizationId == null
                ? repository.list(eventType, actorUserId, clean(query), normalizedPageSize, offset)
                : repository.list(eventType, actorUserId, organizationId, clean(query), normalizedPageSize, offset))
                .stream()
                .map(this::toResponse)
                .toList();
        long total = organizationId == null
                ? repository.count(eventType, actorUserId, clean(query))
                : repository.count(eventType, actorUserId, organizationId, clean(query));
        return new AuditLogPageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public Map<String, Object> summarize(int limit) {
        return summarize(null, limit);
    }

    public Map<String, Object> summarize(UUID organizationId, int limit) {
        int sampleSize = Math.min(Math.max(limit, 50), 1000);
        List<AuditLogResponse> items = (organizationId == null
                ? repository.list(null, null, null, sampleSize, 0)
                : repository.list(null, null, organizationId, null, sampleSize, 0))
                .stream()
                .map(this::toResponse)
                .toList();
        long totalAll = organizationId == null
                ? repository.count(null, null, null)
                : repository.count(null, null, organizationId, null);
        long successCount = items.stream().filter(AuditLogResponse::success).count();
        long failureCount = items.size() - successCount;
        long loginFailures = items.stream()
                .filter(i -> i.eventType() == AuditEventType.LOGIN && !i.success())
                .count();
        Map<String, Long> byType = new LinkedHashMap<>();
        for (AuditLogResponse item : items) {
            String key = item.eventType() == null ? "UNKNOWN" : item.eventType().name();
            byType.merge(key, 1L, Long::sum);
        }
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("totalCount", totalAll);
        summary.put("sampledCount", items.size());
        summary.put("successCount", successCount);
        summary.put("failureCount", failureCount);
        summary.put("loginFailureCount", loginFailures);
        summary.put("byEventType", byType);
        return summary;
    }

    public String exportCsv(AuditEventType eventType, UUID actorUserId, String query, int limit) {
        return exportCsv(eventType, actorUserId, null, query, limit);
    }

    public String exportCsv(AuditEventType eventType, UUID actorUserId, UUID organizationId, String query, int limit) {
        int safeLimit = Math.min(Math.max(limit, 1), 1000);
        List<AuditLogResponse> items = (organizationId == null
                ? repository.list(eventType, actorUserId, clean(query), safeLimit, 0)
                : repository.list(eventType, actorUserId, organizationId, clean(query), safeLimit, 0))
                .stream()
                .map(this::toResponse)
                .toList();
        StringBuilder sb = new StringBuilder("\uFEFF");
        sb.append("id,eventType,actorUserId,actorRole,actorName,action,target,method,path,statusCode,success,ipAddress,detail,createdAt\n");
        for (AuditLogResponse item : items) {
            sb.append(csvCell(item.id())).append(',')
                    .append(csvCell(item.eventType())).append(',')
                    .append(csvCell(item.actorUserId())).append(',')
                    .append(csvCell(item.actorRole())).append(',')
                    .append(csvCell(item.actorName())).append(',')
                    .append(csvCell(item.action())).append(',')
                    .append(csvCell(item.target())).append(',')
                    .append(csvCell(item.method())).append(',')
                    .append(csvCell(item.path())).append(',')
                    .append(csvCell(item.statusCode())).append(',')
                    .append(csvCell(item.success())).append(',')
                    .append(csvCell(item.ipAddress())).append(',')
                    .append(csvCell(item.detail())).append(',')
                    .append(csvCell(item.createdAt())).append('\n');
        }
        return sb.toString();
    }

    static String csvCell(Object raw) {
        String s = raw == null ? "" : String.valueOf(raw);
        if (!s.isEmpty()) {
            char first = s.charAt(0);
            if (first == '=' || first == '+' || first == '-' || first == '@' || first == '\t' || first == '\r') {
                s = "'" + s;
            }
        }
        return "\"" + s.replace("\"", "\"\"") + "\"";
    }

    public static String clientIp(HttpServletRequest request) {
        String forwardedFor = request.getHeader("X-Forwarded-For");
        if (forwardedFor != null && !forwardedFor.isBlank()) {
            return forwardedFor.split(",")[0].trim();
        }
        String realIp = request.getHeader("X-Real-IP");
        if (realIp != null && !realIp.isBlank()) {
            return realIp.trim();
        }
        return request.getRemoteAddr();
    }

    public static String userAgent(HttpServletRequest request) {
        return request.getHeader("User-Agent");
    }

    private AuditLogResponse toResponse(AuditLogRecord record) {
        return new AuditLogResponse(
                record.id(),
                record.eventType(),
                record.actorUserId(),
                record.actorRole(),
                displayName(record),
                record.action(),
                record.target(),
                record.method(),
                record.path(),
                record.statusCode(),
                record.success(),
                record.ipAddress(),
                record.userAgent(),
                record.detail(),
                record.createdAt()
        );
    }

    private String displayName(AuditLogRecord record) {
        String displayName = clean(record.actorDisplayName());
        if (displayName != null) {
            return displayName;
        }
        String username = clean(record.actorUsername());
        return username == null ? "未知用户" : username;
    }

    private String firstRole(IdentityResponse identity) {
        if (identity.roles() == null || identity.roles().isEmpty()) {
            return null;
        }
        return identity.roles().get(0).name();
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
