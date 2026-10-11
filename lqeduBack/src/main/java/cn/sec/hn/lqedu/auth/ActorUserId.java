package cn.sec.hn.lqedu.auth;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Controller 参数标记：注入「当前请求 actor 的用户 id」（P0-2 子束 2）。
 *
 * <p>取值口径由 {@link ActorResolver} 决定（只来自验签令牌；未认证为 {@code null}）。
 * 参数类型必须是 {@code UUID}，可以为 {@code null}（无 actor 的请求）。见
 * {@link ActorArgumentResolver}。
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ActorUserId {
}
