package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiException;
import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Component;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.HandlerInterceptor;
import org.springframework.web.servlet.HandlerMapping;

import java.lang.annotation.Annotation;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 方法级授权拦截器（P0-2 子束 3）：把 Controller 上声明的策略变成强制判定。
 *
 * <p>执行序：在业务参数绑定之前（preHandle）判定，拒绝时不触碰任何业务代码；异常交由
 * {@code ApiExceptionHandler} 统一成 403 的 {message, code} 响应。
 *
 * <p>豁免面只有两类：permitAll 公开路径（与 SecurityConfig 既有白名单同口径）与
 * {@link ServiceEndpoint}（登录前系统端点，凭据形态由安全链按模式控制）。其余端点必须显式
 * 声明 {@link RequireAnyRole} / {@link RequireSelfOrAdmin} / {@link RequireAuthenticated}
 * 之一 —— 未声明即拒绝（fail-closed），并由反射测试保证「每个端点都被显式分类」，
 * 新增端点漏注解会在 CI 失败而非静默放行。
 */
@Component
public class MethodAuthorizationInterceptor implements HandlerInterceptor {

    private static final Logger log = LoggerFactory.getLogger(MethodAuthorizationInterceptor.class);

    /** 与 SecurityConfig / EndpointAuthScanTest 保持同一口径的公开前缀。 */
    private static final List<String> PUBLIC_PATH_PREFIXES = List.of(
            "/api/auth/",
            "/api/system/middleware/health"
    );

    private final AuthorizationService authorizationService;
    private final ActorResolver actorResolver;

    public MethodAuthorizationInterceptor(AuthorizationService authorizationService, ActorResolver actorResolver) {
        this.authorizationService = authorizationService;
        this.actorResolver = actorResolver;
    }

    @Override
    public boolean preHandle(HttpServletRequest request, HttpServletResponse response, Object handler) {
        if (!(handler instanceof HandlerMethod handlerMethod)) {
            return true;
        }
        if (!authorizationService.enforcementEnabled()) {
            return true;
        }
        if (isPublicPath(request.getRequestURI())) {
            return true;
        }
        if (resolveAnnotation(handlerMethod, ServiceEndpoint.class) != null) {
            return true;
        }

        UUID actorId = actorResolver.userId(request).orElse(null);
        if (actorId == null) {
            if (authorizationService.tokenActorRequired()) {
                // bearer 下业务端点只可能以令牌到达（链路只放行令牌 principal）；这里防链路被误改。
                throw new ApiException(HttpStatus.FORBIDDEN, "无权限访问该功能。");
            }
            // dual 过渡期：Basic 直连（无 actor 可判）维持既有行为，方法级授权不参与。
            return true;
        }

        RequireAnyRole anyRole = resolveAnnotation(handlerMethod, RequireAnyRole.class);
        RequireSelfOrAdmin selfOrAdmin = resolveAnnotation(handlerMethod, RequireSelfOrAdmin.class);
        RequireAuthenticated authenticated = resolveAnnotation(handlerMethod, RequireAuthenticated.class);
        if (anyRole == null && selfOrAdmin == null && authenticated == null) {
            deny(request, handlerMethod, actorId, "端点未声明访问策略");
            throw new ApiException(HttpStatus.FORBIDDEN, "无权限访问该功能。");
        }

        List<String> actorRoles = actorRoles(request);
        try {
            if (anyRole != null) {
                authorizationService.requireAnyRole(actorRoles, anyRole.value());
            }
            if (selfOrAdmin != null) {
                authorizationService.requireSelfOrAdmin(actorId, actorRoles,
                        pathVariable(request, selfOrAdmin.value()));
            }
        } catch (ApiException exception) {
            deny(request, handlerMethod, actorId, exception.getMessage());
            throw exception;
        }
        return true;
    }

    private void deny(HttpServletRequest request, HandlerMethod handlerMethod, UUID actorId, String reason) {
        log.warn("方法级授权拒绝: {} {} [{}#{}] actor={} → {}",
                request.getMethod(), request.getRequestURI(),
                handlerMethod.getBeanType().getSimpleName(), handlerMethod.getMethod().getName(),
                actorId, reason);
    }

    /** 方法级注解优先；缺省回落到类级（整个 Controller 共用同一策略）。 */
    private static <A extends Annotation> A resolveAnnotation(HandlerMethod handlerMethod, Class<A> type) {
        A methodLevel = handlerMethod.getMethodAnnotation(type);
        return methodLevel != null ? methodLevel : handlerMethod.getBeanType().getAnnotation(type);
    }

    /** 令牌角色集合优先；dual / legacy 的旧头路径退化为单值角色（沿用子束 2 的统一解析）。 */
    private List<String> actorRoles(HttpServletRequest request) {
        ActorContext.Actor actor = ActorContext.current();
        if (actor != null) {
            return actor.roles();
        }
        return actorResolver.role(request).map(List::of).orElseGet(List::of);
    }

    /** 从 URI 模板变量取路径身份参数；缺失或非 UUID 一律 null（非 admin 将被拒绝）。 */
    private static UUID pathVariable(HttpServletRequest request, String name) {
        Object attribute = request.getAttribute(HandlerMapping.URI_TEMPLATE_VARIABLES_ATTRIBUTE);
        if (!(attribute instanceof Map<?, ?> variables)) {
            return null;
        }
        Object raw = variables.get(name);
        if (raw == null) {
            return null;
        }
        try {
            return UUID.fromString(raw.toString().trim());
        } catch (IllegalArgumentException ignored) {
            return null;
        }
    }

    private static boolean isPublicPath(String path) {
        return PUBLIC_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }
}
