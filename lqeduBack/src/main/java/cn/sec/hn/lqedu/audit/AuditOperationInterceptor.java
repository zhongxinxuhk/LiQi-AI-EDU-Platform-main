package cn.sec.hn.lqedu.audit;

import cn.sec.hn.lqedu.auth.ActorResolver;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.stereotype.Component;
import org.springframework.web.servlet.HandlerInterceptor;

import java.util.Set;

/**
 * 操作审计拦截器。
 *
 * <p>P0-2 子束 2 起 actor 统一经 {@link ActorResolver} 解析；子束 4 起 actor 只来自验签
 * 令牌 —— 伪造身份头不能再污染审计（本类不再读任何身份请求头）。
 */
@Component
public class AuditOperationInterceptor implements HandlerInterceptor {
    private static final Set<String> AUDIT_METHODS = Set.of("GET", "POST", "PUT", "PATCH", "DELETE");

    private final AuditLogService auditLogService;
    private final ActorResolver actorResolver;

    public AuditOperationInterceptor(AuditLogService auditLogService, ActorResolver actorResolver) {
        this.auditLogService = auditLogService;
        this.actorResolver = actorResolver;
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
                actorResolver.userId(request).orElse(null),
                actorResolver.role(request).orElse(null),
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

}
