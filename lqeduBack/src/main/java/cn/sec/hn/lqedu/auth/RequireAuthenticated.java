package cn.sec.hn.lqedu.auth;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 方法级授权注解：只要请求带有已认证的 actor 即可访问（不限定角色）。
 *
 * <p>P0-2 子束 3：用于天然面向全部角色的端点，如 {@code GET /api/admin/ai-models}、
 * {@code GET /api/admin/ai-prompt-templates}（三端均可读）与审计自助写入
 * （{@code POST /api/admin/audit/events}，登录 / 登出 / 切换角色都会写）。
 * 语义上等价于「显式声明：本端点不按角色收窄」，避免依赖「未注解」的默认态。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireAuthenticated {
}
