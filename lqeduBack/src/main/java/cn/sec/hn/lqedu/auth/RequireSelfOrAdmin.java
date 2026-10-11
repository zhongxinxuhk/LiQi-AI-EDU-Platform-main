package cn.sec.hn.lqedu.auth;

import java.lang.annotation.Documented;
import java.lang.annotation.ElementType;
import java.lang.annotation.Retention;
import java.lang.annotation.RetentionPolicy;
import java.lang.annotation.Target;

/**
 * 方法级授权注解：路径身份参数必须等于 actor 的用户 id，或 actor 具备 admin 角色。
 *
 * <p>P0-2 子束 3「归属校验」的统一形态：{@code /api/admin/teachers/{teacherId}/**}、
 * {@code /api/admin/students/{studentId}/**}、{@code /api/admin/iam/users/{id}} 等自维度端点，
 * 其路径变量即「这条数据归谁」。BFF 以服务端会话身份填充该段，本注解让后端也验证一遍
 * （纵深防御，不替代 BFF 的既有校验）。
 *
 * <p>路径变量缺失或无法解析为 UUID 时按「非本人」拒绝（admin 放行，交给参数绑定按 400 处理）。
 */
@Target({ElementType.TYPE, ElementType.METHOD})
@Retention(RetentionPolicy.RUNTIME)
@Documented
public @interface RequireSelfOrAdmin {

    /** 路径变量（URI 模板）名：teacherId / studentId / id / userId。 */
    String value();
}
