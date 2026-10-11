package cn.sec.hn.lqedu.auth;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 标记「登录前系统端点」：由服务账号（Basic）在建立用户会话之前调用，不参与方法级授权。
 *
 * <p>P0-2 子束 3 决策 3：{@code /api/admin/auth/challenges}、{@code .../consume}、
 * {@code /session-guard} 是登录流程的前置调用（此时不存在任何用户令牌），因此在 bearer
 * 模式下保留专用服务账号，并把 Basic 的授权面收窄到这些端点；其余路径只认用户令牌。
 * 本注解把这些端点从「必须被角色策略覆盖」的反射检查中显式豁免出来。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface ServiceEndpoint {
}
