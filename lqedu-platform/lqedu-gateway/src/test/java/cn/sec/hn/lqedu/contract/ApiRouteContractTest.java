package cn.sec.hn.lqedu.contract;

import cn.sec.hn.lqedu.academic.AcademicController;
import cn.sec.hn.lqedu.audit.AuditController;
import cn.sec.hn.lqedu.controller.MiddlewareHealthController;
import cn.sec.hn.lqedu.iam.IamController;
import cn.sec.hn.lqedu.workspace.WorkspaceController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.springframework.core.annotation.AnnotatedElementUtils;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestMethod;

import java.lang.reflect.Method;
import java.util.List;
import java.util.Set;
import java.util.SortedSet;
import java.util.TreeSet;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * HTTP 路由契约基线 [TD-13.2 / ACR 基线]。
 *
 * <p>本测试不启动 Spring 上下文，只反射读取 {@code @RequestMapping} 元注解，
 * 断言"方法 + 路径"集合与基线完全一致。任何新增、删除、改名路由都会在此失败，
 * 迫使开发者在同一次提交里更新基线并说明原因。
 */
class ApiRouteContractTest {

    private static final List<Class<?>> CONTROLLERS = List.of(
            IamController.class,
            AcademicController.class,
            AuditController.class,
            WorkspaceController.class,
            MiddlewareHealthController.class
    );

    /** 基线：55 条路由。顺序无关，集合比较。 */
    private static final String EXPECTED = """
            ANY /api/workspaces/{sessionId}/proxy/{tool}/**
            DELETE /api/admin/academic/classes/{id}/students/{userId}
            DELETE /api/admin/academic/classes/{id}/teachers/{userId}
            DELETE /api/admin/iam/users
            DELETE /api/admin/iam/users/{id}
            DELETE /api/admin/iam/users/{id}/external-identities/{identityId}
            DELETE /api/workspaces/{sessionId}
            GET /api/admin/academic/classes
            GET /api/admin/academic/classes/{id}
            GET /api/admin/academic/students/search
            GET /api/admin/academic/teachers/{teacherId}/classes
            GET /api/admin/audit/logs
            GET /api/admin/audit/logs/export
            GET /api/admin/audit/stats
            GET /api/admin/iam/idp/feishu
            GET /api/admin/iam/idp/feishu/apps
            GET /api/admin/iam/idp/today-campus
            GET /api/admin/iam/smtp
            GET /api/admin/iam/users
            GET /api/admin/iam/users/{id}
            GET /api/auth/feishu/apps
            GET /api/auth/health
            GET /api/system/middleware/health
            POST /api/admin/academic/classes
            POST /api/admin/academic/classes/join
            POST /api/admin/academic/classes/{id}/archive
            POST /api/admin/academic/classes/{id}/students
            POST /api/admin/academic/classes/{id}/students/invitations
            POST /api/admin/academic/classes/{id}/students/{studentId}/accept-invitation
            POST /api/admin/academic/classes/{id}/students/{studentId}/approve-join
            POST /api/admin/academic/classes/{id}/students/{studentId}/reject-invitation
            POST /api/admin/academic/classes/{id}/students/{studentId}/reject-join
            POST /api/admin/academic/classes/{id}/teachers
            POST /api/admin/audit/events
            POST /api/admin/iam/smtp/test
            POST /api/admin/iam/users
            POST /api/admin/iam/users/{id}/freeze
            POST /api/admin/iam/users/{id}/reset-password
            POST /api/admin/iam/users/{id}/unfreeze
            POST /api/auth/feishu/authorization
            POST /api/auth/feishu/callback
            POST /api/auth/password-login
            POST /api/auth/register
            POST /api/auth/register/email-code
            POST /api/auth/today-campus/authorization
            POST /api/auth/today-campus/callback
            POST /api/workspaces/start
            PUT /api/admin/academic/classes/{id}
            PUT /api/admin/iam/idp/feishu
            PUT /api/admin/iam/idp/feishu/apps
            PUT /api/admin/iam/idp/today-campus
            PUT /api/admin/iam/smtp
            PUT /api/admin/iam/users/{id}
            PUT /api/admin/iam/users/{id}/profile
            PUT /api/admin/iam/users/{id}/roles
            """;

    @Test
    @DisplayName("HTTP 路由表与基线一致（55 条）")
    void routesMatchBaseline() {
        SortedSet<String> actual = new TreeSet<>();
        CONTROLLERS.forEach(controller -> actual.addAll(routesOf(controller)));

        SortedSet<String> expected = new TreeSet<>();
        EXPECTED.lines().map(String::trim).filter(line -> !line.isEmpty()).forEach(expected::add);

        SortedSet<String> newlyAdded = new TreeSet<>(actual);
        newlyAdded.removeAll(expected);
        SortedSet<String> removed = new TreeSet<>(expected);
        removed.removeAll(actual);

        assertThat(newlyAdded).as("基线外的路由（需登记后更新本测试）").isEmpty();
        assertThat(removed).as("基线中已不存在的路由（破坏性变更）").isEmpty();
        assertThat(actual).as("路由总数").hasSize(55);
    }

    private static Set<String> routesOf(Class<?> controller) {
        RequestMapping typeMapping = AnnotatedElementUtils.findMergedAnnotation(controller, RequestMapping.class);
        String prefix = firstPath(typeMapping);

        Set<String> routes = new TreeSet<>();
        for (Method method : controller.getDeclaredMethods()) {
            RequestMapping mapping = AnnotatedElementUtils.findMergedAnnotation(method, RequestMapping.class);
            if (mapping == null) {
                continue;
            }
            String[] paths = mapping.path().length == 0 ? new String[]{""} : mapping.path();
            if (mapping.method().length == 0) {
                for (String path : paths) {
                    routes.add("ANY " + join(prefix, path));
                }
            } else {
                for (RequestMethod verb : mapping.method()) {
                    for (String path : paths) {
                        routes.add(verb.name() + " " + join(prefix, path));
                    }
                }
            }
        }
        return routes;
    }

    private static String firstPath(RequestMapping mapping) {
        if (mapping == null || mapping.path().length == 0) {
            return "";
        }
        return mapping.path()[0];
    }

    private static String join(String prefix, String path) {
        String left = prefix == null ? "" : prefix.trim();
        String right = path == null ? "" : path.trim();
        if (left.isEmpty()) {
            return right.startsWith("/") ? right : "/" + right;
        }
        String base = left.endsWith("/") ? left.substring(0, left.length() - 1) : left;
        if (right.isEmpty()) {
            return base;
        }
        return base + (right.startsWith("/") ? right : "/" + right);
    }
}