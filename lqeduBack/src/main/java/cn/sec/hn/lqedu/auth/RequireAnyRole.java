package cn.sec.hn.lqedu.auth;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 方法级授权注解：要求当前 actor 具备所列角色中的任意一个（不区分大小写）。
 *
 * <p>P0-2 子束 3：判定由 {@link MethodAuthorizationInterceptor} + {@link AuthorizationService}
 * 统一执行，Controller 不再自行拼角色判断。admin 恒为超集 —— 命中 admin 直接放行
 * （角色矩阵里 admin 一列即「全部放行」）。
 *
 * <p>可标注在类（整个 Controller）或方法上；方法级注解覆盖类级同型注解。判定只在
 * {@code lqedu.auth.mode != legacy} 且请求能解析出 actor 时生效（见立项报告 §五·补 决策 2）。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireAnyRole {

    /** 允许的角色（与令牌 / 旧头角色同词表：student / teacher / admin），任一命中即放行。 */
    String[] value();
}
