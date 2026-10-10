package cn.sec.hn.lqedu.auth;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * Controller 参数标记：注入「当前请求 actor 的单值角色」（P0-2 子束 2，审计 / 兼容位专用）。
 *
 * <p>令牌含用户的全部角色、不含「当前激活角色」，故取第一个；<b>判断是否具备某角色请用
 * {@link ActorResolver#hasRole}</b>，不要用本参数做等值判断。参数类型必须是 {@code String}，
 * 可以为 {@code null}。见 {@link ActorArgumentResolver}。
 */
@Target(ElementType.PARAMETER)
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ActorRole {
}
