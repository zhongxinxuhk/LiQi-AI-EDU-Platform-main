package cn.sec.hn.lqedu.audit;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;
import java.util.UUID;

@Component
public class AuditOperationInterceptor implements HandlerInterceptor {
    private static final Set<String> AUDIT_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private final AuditLogService auditLogService;

    public AuditOperationInterceptor(AuditLogService auditLogService) {
        this.auditLogService = auditLogService;
    }

    @Override
    public void afterCompletion(
            HttpServletRequest request,
            HttpServletResponse response,
            Object handler,
            Exception ex
    ) {
        String method = request.getMethod();
        String path = request.getRequestURI();
        if (!shouldRecord(method, path)) {
            return;
        }

        auditLogService.recordOperation(
                parseUuid(request.getHeader("X-LQEDU-Actor-User-Id")),
                request.getHeader("X-LQEDU-Actor-Role"),
                actionLabel(method),
                path,
                method,
                path,
                response.getStatus(),
                AuditLogService.clientIp(request),
                AuditLogService.userAgent(request),
                ex == null ? null : ex.getMessage()
        );
    }

    private boolean shouldRecord(String method, String path) {
        return AUDIT_METHODS.contains(method)
                && path.startsWith("/api/")
                && !path.startsWith("/api/auth/")
                && !path.startsWith("/api/admin/audit/")
                && !path.startsWith("/api/system/middleware/health");
    }

    private String actionLabel(String method) {
        return switch (method) {
            case "GET" -> "查看";
            case "POST" -> "创建或提交";
            case "PUT", "PATCH" -> "修改";
            case "DELETE" -> "删除";
            default -> "用户操作";
        };
    }

    private UUID parseUuid(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        try {
            return UUID.fromString(value);
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }
}
