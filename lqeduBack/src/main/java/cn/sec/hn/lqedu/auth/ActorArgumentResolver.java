package cn.sec.hn.lqedu.auth;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.core.MethodParameter;
import org.springframework.stereotype.Component;
import org.springframework.web.bind.support.WebDataBinderFactory;
import org.springframework.web.context.request.NativeWebRequest;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.method.support.ModelAndViewContainer;

import java.util.UUID;

/**
 * 把 {@link ActorUserId} / {@link ActorRole} 参数注入为 {@link ActorResolver} 的解析结果
 * （P0-2 子束 2）。Controller 因此不再接触任何身份请求头 ——
 * 终态（子束 4）下参数即令牌 actor，未认证时为 {@code null}。
 *
 * <p>由 {@code config/WebConfig} 注册。自定义解析器在 Spring 的兜底解析器（「按名取请求参数」）
 * 之前匹配，故 {@code UUID} / {@code String} 这类简单类型不会被兜底逻辑抢先解析成 null。
 */
@Component
public class ActorArgumentResolver implements HandlerMethodArgumentResolver {

    private final ActorResolver actorResolver;

    public ActorArgumentResolver(ActorResolver actorResolver) {
        this.actorResolver = actorResolver;
    }

    @Override
    public boolean supportsParameter(MethodParameter parameter) {
        if (parameter.hasParameterAnnotation(ActorUserId.class)) {
            return UUID.class.equals(parameter.getParameterType());
        }
        if (parameter.hasParameterAnnotation(ActorRole.class)) {
            return String.class.equals(parameter.getParameterType());
        }
        return false;
    }

    @Override
    public Object resolveArgument(
            MethodParameter parameter,
            ModelAndViewContainer mavContainer,
            NativeWebRequest webRequest,
            WebDataBinderFactory binderFactory
    ) {
        HttpServletRequest request = webRequest.getNativeRequest(HttpServletRequest.class);
        if (parameter.hasParameterAnnotation(ActorUserId.class)) {
            return actorResolver.userId(request).orElse(null);
        }
        return actorResolver.role(request).orElse(null);
    }
}
