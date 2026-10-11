package cn.sec.hn.lqedu.config;

import cn.sec.hn.lqedu.auth.ActorArgumentResolver;
import cn.sec.hn.lqedu.auth.MethodAuthorizationInterceptor;
import cn.sec.hn.lqedu.audit.AuditOperationInterceptor;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.method.support.HandlerMethodArgumentResolver;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

import java.util.List;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final AuditOperationInterceptor auditOperationInterceptor;
    private final ActorArgumentResolver actorArgumentResolver;
    private final MethodAuthorizationInterceptor methodAuthorizationInterceptor;

    public WebConfig(
            AuditOperationInterceptor auditOperationInterceptor,
            ActorArgumentResolver actorArgumentResolver,
            MethodAuthorizationInterceptor methodAuthorizationInterceptor
    ) {
        this.auditOperationInterceptor = auditOperationInterceptor;
        this.actorArgumentResolver = actorArgumentResolver;
        this.methodAuthorizationInterceptor = methodAuthorizationInterceptor;
    }

    /**
     * 拦截器执行序（P0-2 子束 3）：方法级授权（order 0）先于审计（order 10）。
     * 授权拒绝时业务不被触达；审计仍在 afterCompletion 记录被拒绝的请求（审计口径不变）。
     */
    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(auditOperationInterceptor)
                .addPathPatterns("/api/**")
                .order(10);
        registry.addInterceptor(methodAuthorizationInterceptor)
                .addPathPatterns("/api/**")
                .order(0);
    }

    /**
     * 注册 actor 参数解析器（P0-2 子束 2）：{@code @ActorUserId} / {@code @ActorRole} 参数
     * 由 {@link ActorArgumentResolver} 注入，Controller 不再直接读旧身份头。
     */
    @Override
    public void addArgumentResolvers(List<HandlerMethodArgumentResolver> resolvers) {
        resolvers.add(actorArgumentResolver);
    }
}
