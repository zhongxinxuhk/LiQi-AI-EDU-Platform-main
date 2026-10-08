package cn.sec.hn.lqedu.audit;

import cn.sec.hn.lqedu.iam.IdentityResponse;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Set;
import java.util.UUID;

@Service
public class AuditLogService {
    /** actor 角色头白名单（P1-8）：与 AuthRole 三值一致，见 normalizeActorRole。 */
    private static final Set<String> ACTOR_ROLES = Set.of("student", "teacher", "admin");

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
                normalizeActorRole(actorRole),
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
                normalizeActorRole(actorRole),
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
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 10), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<AuditLogResponse> items = repository.list(eventType, actorUserId, clean(query), normalizedPageSize, offset)
                .stream()
                .map(this::toResponse)
                .toList();
        long total = repository.count(eventType, actorUserId, clean(query));
        return new AuditLogPageResponse(items, total, normalizedPage, normalizedPageSize);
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

    /**
     * 归一化请求头来源的 actor 角色（P1-8 收口）。
     *
     * <p>后端在 P0-2 立项前信任 {@code X-LQEDU-Actor-Role}，但它是<b>外部字符串</b>：
     * 未校验直接落库会以任意长文本污染审计（{@code audit_log.actor_role} 仅 VARCHAR(32)），
     * 也可能把伪造角色写进归属记录。只接受与 {@code AuthRole} 相同的三个角色，
     * 其余一律记为 null（未知角色）——不转发原文，也不把它当合法身份。
     */
    static String normalizeActorRole(String value) {
        String cleaned = clean(value);
        return cleaned != null && ACTOR_ROLES.contains(cleaned) ? cleaned : null;
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
