package cn.sec.hn.lqedu.security;

import cn.sec.hn.lqedu.alert.AlertService;
import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.auth.AuthSessionStateService;
import cn.sec.hn.lqedu.auth.AuthTokenService;
import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireAuthenticated;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import cn.sec.hn.lqedu.auth.ServiceEndpoint;
import cn.sec.hn.lqedu.notification.NotificationSendRequest;
import cn.sec.hn.lqedu.notification.NotificationService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.test.context.TestConfiguration;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.context.annotation.Bean;
import org.springframework.http.HttpHeaders;
import org.springframework.http.HttpMethod;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.request.MockHttpServletRequestBuilder;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import javax.sql.DataSource;
import java.sql.SQLException;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.regex.Matcher;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P0-2 子束 3「方法级授权」双锁（立项报告 §五·补 §7 的第 1、2、3 层）。
 *
 * <p>第一层 —— 分类反射钉死：枚举全部端点，与 {@link #PINNED_POLICIES} 钉死表双向比对；
 * 非公开端点必须显式声明 {@code RequireAnyRole / RequireSelfOrAdmin / RequireAuthenticated / ServiceEndpoint}
 * 之一（fail-closed：漏注解即失败，而不是静默放行）。
 *
 * <p>第二层 —— bearer 下真实令牌 HTTP 矩阵：匿名一律 401；策略外角色一律 403；策略内角色
 * 「非 401/403 即放行」（无库环境下业务层返回 400/415/500 均算放行，授权层的判定与业务成败无关）。
 * self 端点同时验证「本人放行 / 跨用户 403」。
 *
 * <p>第三层 —— 代表端点正例（业务打桩 200）与越权负例（403 且业务未被调用）。
 *
 * <p>矩阵会把「策略内」请求真实送进业务层，因此数据源被替换成「取连接即抛」的桩
 * （见 {@link NoDatabaseConfiguration}）：业务层瞬时失败（500），本测试只关心授权层是否放行，
 * 绝不允许这些请求触达开发者本机的真实 PG（既有测试约定）。
 */
@SpringBootTest(properties = {
        "lqedu.exams.auto-submit-enabled=false",
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "spring.security.user.password=role-matrix-bearer-test-only",
        "lqedu.auth.mode=bearer",
        "lqedu.auth.jwt-secret=role-matrix-bearer-secret-0123456789abcdef",
        "spring.datasource.url=jdbc:postgresql://127.0.0.1:1/lqedu_role_matrix_test",
        "spring.datasource.hikari.maximum-pool-size=1"
})
@AutoConfigureMockMvc
class RoleMatrixBearerModeTest {

    /** 取连接必然失败的数据源桩：让业务层立刻失败（500），不触达任何真实库。 */
    @TestConfiguration
    static class NoDatabaseConfiguration {

        @Bean
        DataSource dataSource() throws SQLException {
            DataSource dataSource = mock(DataSource.class);
            when(dataSource.getConnection()).thenThrow(new SQLException("role-matrix-test: no database"));
            return dataSource;
        }
    }

    /** 与 MethodAuthorizationInterceptor / EndpointAuthScanTest 同一口径的公开面。 */
    private static final List<String> PUBLIC_PATH_PREFIXES = List.of(
            "/api/auth/",
            "/api/system/middleware/health"
    );

    private static final UUID STUDENT_ID = UUID.fromString("a1000000-0000-4000-8000-000000000001");
    private static final UUID TEACHER_ID = UUID.fromString("b2000000-0000-4000-8000-000000000002");
    private static final UUID ADMIN_ID = UUID.fromString("c3000000-0000-4000-8000-000000000003");
    private static final UUID OTHER_ID = UUID.fromString("d4000000-0000-4000-8000-000000000004");
    private static final UUID ALERT_ID = UUID.fromString("e5000000-0000-4000-8000-000000000005");

    private static final String PROBE = "scan-probe";
    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{[^}]+}");
    private static final Pattern POLICY_ROLES = Pattern.compile("^RequireAnyRole\\((.+)\\)$");
    private static final Pattern POLICY_SELF = Pattern.compile("^RequireSelfOrAdmin\\((.+)\\)$");

    private record Role(String name, UUID id) {
    }

    private static final Role STUDENT = new Role("student", STUDENT_ID);
    private static final Role TEACHER = new Role("teacher", TEACHER_ID);
    private static final Role ADMIN = new Role("admin", ADMIN_ID);
    private static final List<Role> ROLES = List.of(STUDENT, TEACHER, ADMIN);

    /**
     * 端点 → 策略 钉死表（2026-10-11 全量 185 条，与立项报告 §五·补 的决策逐条对应）。
     * 新增 / 删除端点或调整策略必须同步本表 —— 比对失败就是评审信号，不是改表了事。
     */
    private static final Map<String, String> PINNED_POLICIES = parsePinned("""
            DELETE /api/admin/academic/classes/{id}/students/{userId}|RequireAnyRole(admin)
            DELETE /api/admin/academic/classes/{id}/teachers/{userId}|RequireAnyRole(admin)
            DELETE /api/admin/courses/{id}/classes/{classId}|RequireAnyRole(admin)
            DELETE /api/admin/courses/{id}/teachers/{userId}|RequireAnyRole(admin)
            DELETE /api/admin/iam/users/{id}/external-identities/{identityId}|RequireAnyRole(admin)
            DELETE /api/admin/iam/users/{id}|RequireAnyRole(admin)
            DELETE /api/admin/iam/users|RequireAnyRole(admin)
            DELETE /api/admin/teachers/{teacherId}/classes/{classId}/students/{studentId}|RequireSelfOrAdmin(teacherId)
            DELETE /api/admin/teachers/{teacherId}/courses/{courseId}/classes/{classId}|RequireSelfOrAdmin(teacherId)
            GET /api/admin/academic/classes/{id}|RequireAnyRole(admin)
            GET /api/admin/academic/classes|RequireAnyRole(admin)
            GET /api/admin/academic/students/search|RequireAnyRole(teacher)
            GET /api/admin/academic/teachers/{teacherId}/classes|RequireSelfOrAdmin(teacherId)
            GET /api/admin/ai-call-logs|RequireAnyRole(admin)
            GET /api/admin/ai-model-providers|RequireAnyRole(admin)
            GET /api/admin/ai-models|RequireAuthenticated
            GET /api/admin/ai-prompt-templates|RequireAuthenticated
            GET /api/admin/alerts/summary|RequireAnyRole(admin)
            GET /api/admin/alerts|RequireAnyRole(admin)
            GET /api/admin/audit/logs|RequireAuthenticated
            GET /api/admin/chapters/{chapterId}/resources|RequireAnyRole(admin)
            GET /api/admin/classes/{classId}/courses|RequireAnyRole(admin)
            GET /api/admin/compliance/items|RequireAnyRole(admin)
            GET /api/admin/compliance/summary|RequireAnyRole(admin)
            GET /api/admin/course-templates|RequireAnyRole(admin)
            GET /api/admin/courses/{courseId}/chapters|RequireAnyRole(admin)
            GET /api/admin/courses/{id}|RequireAnyRole(admin)
            GET /api/admin/courses|RequireAnyRole(admin)
            GET /api/admin/dashboard/summary|RequireAnyRole(admin)
            GET /api/admin/datasets|RequireAnyRole(teacher)
            GET /api/admin/experiment-templates|RequireAnyRole(admin)
            GET /api/admin/iam/idp/feishu|RequireAnyRole(admin)
            GET /api/admin/iam/idp/today-campus|RequireAnyRole(admin)
            GET /api/admin/iam/smtp|RequireAnyRole(admin)
            GET /api/admin/iam/users/{id}|RequireSelfOrAdmin(id)
            GET /api/admin/iam/users/{userId}/avatar|RequireSelfOrAdmin(userId)
            GET /api/admin/iam/users/{userId}/two-factor|RequireSelfOrAdmin(userId)
            GET /api/admin/iam/users|RequireAnyRole(admin)
            GET /api/admin/lab-images|RequireAnyRole(teacher)
            GET /api/admin/platform-settings|RequireAnyRole(admin)
            GET /api/admin/resources/compute|RequireAnyRole(admin)
            GET /api/admin/resources/storage|RequireAnyRole(admin)
            GET /api/admin/students/{studentId}/agent/flows|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/agent/runs/{runId}|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/agent/runs|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/applications|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/applications|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/applications/{applicationId}|RequireSelfOrAdmin(studentId)
            GET /api/admin/applications|RequireAnyRole(admin)
            POST /api/admin/applications/{applicationId}/review|RequireAnyRole(admin)
            GET /api/admin/students/{studentId}/assignments/{assignmentId}/submissions|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/competitions|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/courses/{courseId}/analytics|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/courses/{courseId}/assignments|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/courses/{courseId}/curriculum|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/courses/{courseId}/experiments|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/courses|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/exams|RequireSelfOrAdmin(studentId)
            GET /api/admin/teacher-exams|RequireAnyRole(teacher)
            POST /api/admin/teacher-exams|RequireAnyRole(teacher)
            GET /api/admin/teacher-exams/{examId}|RequireAnyRole(teacher)
            POST /api/admin/teacher-exams/{examId}/publish|RequireAnyRole(teacher)
            GET /api/admin/teacher-exams/{examId}/submissions/{studentId}|RequireAnyRole(teacher)
            POST /api/admin/teacher-exams/{examId}/submissions/{studentId}/review|RequireAnyRole(teacher)
            GET /api/admin/students/{studentId}/exams/{examId}|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/exams/{examId}/start|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/exams/{examId}/submissions|RequireSelfOrAdmin(studentId)
            PUT /api/admin/students/{studentId}/exams/{examId}/draft|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/labs/{labId}|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/labs|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/notifications/unread-count|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/notifications/{notificationId}|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/notifications|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/preferences|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/profile/summary|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/rag/bases|RequireSelfOrAdmin(studentId)
            GET /api/admin/students/{studentId}/schedule|RequireSelfOrAdmin(studentId)
            GET /api/admin/teachers/{teacherId}/agent/flows|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/assignments/{assignmentId}/analytics|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/assignments/{assignmentId}/missing-students|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/assignments/{assignmentId}/submissions|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/assignments|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/chapters/{chapterId}/resources|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/classes/{classId}/students|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/classes/{classId}|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/courses/{courseId}/chapters|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/courses/{courseId}/gradebook|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/courses/{courseId}|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/courses|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/dashboard|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/experiment-templates|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/rag/bases|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/score-jobs/{jobId}|RequireSelfOrAdmin(teacherId)
            GET /api/admin/teachers/{teacherId}/submissions/{submissionId}/score-jobs|RequireSelfOrAdmin(teacherId)
            GET /api/admin/users/{userId}/ai-call-logs|RequireSelfOrAdmin(userId)
            GET /api/auth/health|UNCLASSIFIED
            GET /api/system/middleware/health|UNCLASSIFIED
            GET /api/workspaces/capability|RequireAuthenticated
            GET /api/workspaces/{sessionId}/proxy/{tool}/**|RequireAuthenticated
            POST /api/admin/academic/classes/join|RequireAnyRole(student)
            POST /api/admin/academic/classes/{id}/archive|RequireAnyRole(admin)
            POST /api/admin/academic/classes/{id}/students/invitations|RequireAnyRole(teacher)
            POST /api/admin/academic/classes/{id}/students/{studentId}/accept-invitation|RequireSelfOrAdmin(studentId)
            POST /api/admin/academic/classes/{id}/students/{studentId}/approve-join|RequireAnyRole(teacher)
            POST /api/admin/academic/classes/{id}/students/{studentId}/reject-invitation|RequireSelfOrAdmin(studentId)
            POST /api/admin/academic/classes/{id}/students/{studentId}/reject-join|RequireAnyRole(teacher)
            POST /api/admin/academic/classes/{id}/students|RequireAnyRole(admin)
            POST /api/admin/academic/classes/{id}/teachers|RequireAnyRole(admin)
            POST /api/admin/academic/classes|RequireAnyRole(admin)
            POST /api/admin/ai-model-providers/{id}/disable|RequireAnyRole(admin)
            POST /api/admin/ai-model-providers/{id}/enable|RequireAnyRole(admin)
            POST /api/admin/ai-model-providers|RequireAnyRole(admin)
            POST /api/admin/ai-models|RequireAnyRole(admin)
            POST /api/admin/ai-prompt-templates/{id}/activate|RequireAnyRole(teacher)
            POST /api/admin/ai-prompt-templates/{id}/archive|RequireAnyRole(teacher)
            POST /api/admin/ai-prompt-templates|RequireAnyRole(teacher)
            POST /api/admin/alerts/{alertId}/acknowledge|RequireAnyRole(admin)
            POST /api/admin/audit/events|RequireAuthenticated
            POST /api/admin/auth/challenges/{challengeId}/consume|ServiceEndpoint
            POST /api/admin/auth/challenges|ServiceEndpoint
            POST /api/admin/auth/session-guard|ServiceEndpoint
            POST /api/admin/chapters/{chapterId}/archive|RequireAnyRole(admin)
            POST /api/admin/chapters/{chapterId}/resources|RequireAnyRole(admin)
            POST /api/admin/courses/{courseId}/chapters|RequireAnyRole(admin)
            POST /api/admin/courses/{id}/archive|RequireAnyRole(admin)
            POST /api/admin/courses/{id}/classes|RequireAnyRole(admin)
            POST /api/admin/courses/{id}/teachers|RequireAnyRole(admin)
            POST /api/admin/courses|RequireAnyRole(admin)
            POST /api/admin/datasets|RequireAnyRole(admin)
            POST /api/admin/experiment-templates/{id}/archive|RequireAnyRole(admin)
            POST /api/admin/experiment-templates/{id}/publish|RequireAnyRole(admin)
            POST /api/admin/experiment-templates|RequireAnyRole(admin)
            POST /api/admin/iam/smtp/test|RequireAnyRole(admin)
            POST /api/admin/iam/users/{id}/freeze|RequireAnyRole(admin)
            POST /api/admin/iam/users/{id}/reset-password|RequireSelfOrAdmin(id)
            POST /api/admin/iam/users/{id}/unfreeze|RequireAnyRole(admin)
            POST /api/admin/iam/users/{userId}/avatar|RequireSelfOrAdmin(userId)
            POST /api/admin/iam/users/{userId}/two-factor/confirm|RequireSelfOrAdmin(userId)
            POST /api/admin/iam/users/{userId}/two-factor/disable|RequireSelfOrAdmin(userId)
            POST /api/admin/iam/users/{userId}/two-factor/enroll|RequireSelfOrAdmin(userId)
            POST /api/admin/iam/users|RequireAnyRole(admin)
            POST /api/admin/lab-images/{id}/deprecate|RequireAnyRole(admin)
            POST /api/admin/lab-images/{id}/publish|RequireAnyRole(admin)
            POST /api/admin/lab-images|RequireAnyRole(admin)
            POST /api/admin/notifications|RequireAnyRole(teacher)
            POST /api/admin/resources/{resourceId}/archive|RequireAnyRole(admin)
            POST /api/admin/students/{studentId}/agent/runs|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/ai/chat|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/assignments/{assignmentId}/submissions|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/notifications/read-all|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/notifications/{notificationId}/read|RequireSelfOrAdmin(studentId)
            POST /api/admin/students/{studentId}/rag/bases/{baseId}/query|RequireSelfOrAdmin(studentId)
            POST /api/admin/teachers/{teacherId}/agent/flows/{flowId}/archive|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/agent/flows/{flowId}/publish|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/agent/flows|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/assignments/{assignmentId}/auto-grade|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/assignments/{assignmentId}/close|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/assignments/{assignmentId}/publish|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/assignments|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/chapters/{chapterId}/archive|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/chapters/{chapterId}/resources|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/classes/{classId}/students|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/courses/{courseId}/chapters|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/courses/{courseId}/classes|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/datasets|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/experiment-templates/{templateId}/archive|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/experiment-templates/{templateId}/publish|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/experiment-templates|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/lab-images/{imageId}/deprecate|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/lab-images/{imageId}/publish|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/lab-images|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/rag/bases/{baseId}/documents|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/rag/bases|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/resources/{resourceId}/archive|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/submissions/{submissionId}/grade|RequireSelfOrAdmin(teacherId)
            POST /api/admin/teachers/{teacherId}/submissions/{submissionId}/score-job|RequireSelfOrAdmin(teacherId)
            POST /api/auth/feishu/authorization|UNCLASSIFIED
            POST /api/auth/feishu/callback|UNCLASSIFIED
            POST /api/auth/password-login|UNCLASSIFIED
            POST /api/auth/register/email-code|UNCLASSIFIED
            POST /api/auth/register|UNCLASSIFIED
            POST /api/auth/today-campus/authorization|UNCLASSIFIED
            POST /api/auth/today-campus/callback|UNCLASSIFIED
            POST /api/auth/token/refresh|UNCLASSIFIED
            POST /api/workspaces/start|RequireAuthenticated
            POST /api/workspaces/{sessionId}/stop|RequireAuthenticated
            PUT /api/admin/academic/classes/{id}|RequireAnyRole(admin)
            PUT /api/admin/chapters/{chapterId}|RequireAnyRole(admin)
            PUT /api/admin/courses/{id}|RequireAnyRole(admin)
            PUT /api/admin/iam/idp/feishu|RequireAnyRole(admin)
            PUT /api/admin/iam/idp/today-campus|RequireAnyRole(admin)
            PUT /api/admin/iam/smtp|RequireAnyRole(admin)
            PUT /api/admin/iam/users/{id}/profile|RequireSelfOrAdmin(id)
            PUT /api/admin/iam/users/{id}/roles|RequireAnyRole(admin)
            PUT /api/admin/iam/users/{id}|RequireAnyRole(admin)
            PUT /api/admin/platform-settings|RequireAnyRole(admin)
            PUT /api/admin/students/{studentId}/preferences|RequireSelfOrAdmin(studentId)
            PUT /api/admin/teachers/{teacherId}/chapters/{chapterId}|RequireSelfOrAdmin(teacherId)
            PUT /api/admin/teachers/{teacherId}/courses/{courseId}|RequireSelfOrAdmin(teacherId)
            """);

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    @Autowired
    private AuthTokenService tokenService;

    @MockitoBean
    private AuthSessionStateService authSessionStateService;

    @MockitoBean
    private AuditLogService auditLogService;

    @MockitoBean
    private AlertService alertService;

    @MockitoBean
    private NotificationService notificationService;

    private final Map<Role, String> tokenCache = new HashMap<>();
    private final Map<String, Boolean> multipartEndpoints = new HashMap<>();

    /* ── 第一层：分类反射钉死 ── */

    @Test
    void endpointPoliciesArePinned() {
        Map<String, String> discovered = discoverPolicies();

        assertThat(discovered)
                .as("端点集合或策略与钉死表不一致：新增/删除端点、调整策略，都必须同步本表并复核立项报告 §五·补")
                .containsExactlyInAnyOrderEntriesOf(PINNED_POLICIES);
        assertThat(discovered)
                .as("端点枚举疑似失效（预期不少于 180 条），钉死测试不允许静默空转")
                .hasSizeGreaterThanOrEqualTo(180);
    }

    @Test
    void unclassifiedEndpointsAreExactlyThePublicSurface() {
        List<String> violations = new ArrayList<>();
        discoverPolicies().forEach((endpoint, policy) -> {
            boolean publicPath = isPublic(pathOf(endpoint));
            boolean unclassified = "UNCLASSIFIED".equals(policy);
            if (publicPath != unclassified) {
                violations.add(endpoint + " -> " + policy);
            }
        });

        assertThat(violations)
                .as("公开面与分类口径错位：公开路径可不分类；非公开端点必须显式声明策略（fail-closed）")
                .isEmpty();
    }

    /* ── 第二层：匿名 401 + 角色矩阵 ── */

    @Test
    void anonymousRequestsGet401OnEveryNonPublicEndpoint() throws Exception {
        List<String> violations = new ArrayList<>();
        for (String endpoint : PINNED_POLICIES.keySet()) {
            if (isPublic(pathOf(endpoint))) {
                continue;
            }
            int statusCode = perform(endpoint, Map.of(), null);
            if (statusCode != 401) {
                violations.add(endpoint + " -> " + statusCode);
            }
        }

        assertThat(violations)
                .as("非公开端点未拒绝匿名请求（预期一律 401；5xx = 业务代码被提前触达）")
                .isEmpty();
    }

    @Test
    void roleMatrixMatchesPinnedPolicies() throws Exception {
        List<String> violations = new ArrayList<>();
        for (Map.Entry<String, String> entry : PINNED_POLICIES.entrySet()) {
            String endpoint = entry.getKey();
            String policy = entry.getValue();
            if ("UNCLASSIFIED".equals(policy)) {
                continue;
            }
            for (Role role : ROLES) {
                if ("RequireAuthenticated".equals(policy) || "ServiceEndpoint".equals(policy)) {
                    expectAllowed(endpoint, role, Map.of(), violations);
                } else if (POLICY_ROLES.matcher(policy).matches()) {
                    Set<String> allowedRoles = new LinkedHashSet<>(Arrays.asList(
                            POLICY_ROLES.matcher(policy).replaceFirst("$1").split(",")));
                    if (role == ADMIN || allowedRoles.contains(role.name())) {
                        expectAllowed(endpoint, role, Map.of(), violations);
                    } else {
                        expectStatus(endpoint, role, Map.of(), 403, violations);
                    }
                } else if (POLICY_SELF.matcher(policy).matches()) {
                    String variable = POLICY_SELF.matcher(policy).replaceFirst("$1");
                    if (role == ADMIN) {
                        expectAllowed(endpoint, role, Map.of(), violations);
                    } else {
                        expectAllowed(endpoint, role, Map.of(variable, role.id()), violations);
                        expectStatus(endpoint, role, Map.of(variable, OTHER_ID), 403, violations);
                    }
                } else {
                    violations.add(endpoint + " 未知策略：" + policy);
                }
            }
        }

        assertThat(violations)
                .as("HTTP 角色矩阵与钉死策略不一致（[角色] 端点 -> 实际状态码）")
                .isEmpty();
    }

    /* ── 第三层：代表端点正例 + 越权负例（业务是否被触达） ── */

    @Test
    void representativeAllowedRequestsReachBusinessLayer() throws Exception {
        // admin 打 admin-only 端点：业务收到令牌 actor。
        mockMvc.perform(request(HttpMethod.POST, "/api/admin/alerts/" + ALERT_ID + "/acknowledge")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(ADMIN)))
                .andExpect(status().isOk());
        verify(alertService).acknowledge(eq(ADMIN_ID), eq(ALERT_ID));

        // teacher 打 teacher 策略端点：isTeacher=true 由令牌角色集合驱动。
        mockMvc.perform(request(HttpMethod.POST, "/api/admin/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(TEACHER))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isOk());
        verify(notificationService).sendNotification(
                eq(TEACHER_ID), any(NotificationSendRequest.class), eq(true));

        // student 打本人维度端点：本人放行。
        mockMvc.perform(request(HttpMethod.GET, "/api/admin/students/" + STUDENT_ID + "/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(STUDENT)))
                .andExpect(status().isOk());

        // 越权负例：student 访问他人维度 → 403 且业务未被调用。
        mockMvc.perform(request(HttpMethod.GET, "/api/admin/students/" + TEACHER_ID + "/notifications")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + token(STUDENT)))
                .andExpect(status().isForbidden());
        verify(notificationService, never()).listForStudent(eq(TEACHER_ID), anyInt(), anyInt());
    }

    /** R4 入参身份绑定（workspaces start / stop / proxy）：伪造他人 userId 在触达业务之前即 403。 */
    @Test
    void workspaceInputIdentityIsBoundToTokenActor() throws Exception {
        String sessionId = "f6000000-0000-4000-8000-000000000006";
        String studentToken = token(STUDENT);

        mockMvc.perform(request(HttpMethod.POST, "/api/workspaces/start")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + OTHER_ID + "\",\"labId\":\"lab-1\",\"workbenchType\":\"jupyter\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(request(HttpMethod.POST, "/api/workspaces/" + sessionId + "/stop")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + OTHER_ID + "\"}"))
                .andExpect(status().isForbidden());
        mockMvc.perform(request(HttpMethod.GET, "/api/workspaces/" + sessionId + "/proxy/jupyter?userId=" + OTHER_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(status().isForbidden());

        // 入参 == actor：授权层放行（三个端点都因取不到库连接在业务层失败 5xx，均视为放行）。
        mockMvc.perform(request(HttpMethod.POST, "/api/workspaces/start")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + STUDENT_ID + "\",\"labId\":\"lab-1\",\"workbenchType\":\"jupyter\"}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
        mockMvc.perform(request(HttpMethod.POST, "/api/workspaces/" + sessionId + "/stop")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"userId\":\"" + STUDENT_ID + "\"}"))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
        mockMvc.perform(request(HttpMethod.GET, "/api/workspaces/" + sessionId + "/proxy/jupyter?userId=" + STUDENT_ID)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + studentToken))
                .andExpect(result -> assertThat(result.getResponse().getStatus()).isNotIn(401, 403));
    }

    /* ── 辅助 ── */

    private void expectAllowed(String endpoint, Role role, Map<String, UUID> overrides, List<String> violations)
            throws Exception {
        int statusCode = perform(endpoint, overrides, role);
        if (statusCode == 401 || statusCode == 403) {
            violations.add(endpoint + " [" + role.name() + "] -> " + statusCode + "（策略内角色被拦截）");
        }
    }

    private void expectStatus(String endpoint, Role role, Map<String, UUID> overrides, int expected,
            List<String> violations) throws Exception {
        int statusCode = perform(endpoint, overrides, role);
        if (statusCode != expected) {
            violations.add(endpoint + " [" + role.name() + "] -> " + statusCode + "（预期 " + expected + "）");
        }
    }

    private int perform(String endpoint, Map<String, UUID> pathOverrides, Role role) throws Exception {
        int space = endpoint.indexOf(' ');
        HttpMethod method = HttpMethod.valueOf(endpoint.substring(0, space));
        MockHttpServletRequestBuilder builder = request(method, materialize(endpoint.substring(space + 1), pathOverrides));
        if (consumesMultipart(endpoint)) {
            // 只有带 multipart/form-data 的请求才会被该映射选中 —— 否则拦截器根本不在链上，
            // 矩阵会误判成「未拦截」；内容合法性不参与授权断言。
            builder.contentType(MediaType.MULTIPART_FORM_DATA);
        }
        if (role != null) {
            builder.header(HttpHeaders.AUTHORIZATION, "Bearer " + token(role));
        }
        return mockMvc.perform(builder).andReturn().getResponse().getStatus();
    }

    /** 该端点是否声明了 consumes（当前唯一形态：头像上传的 multipart/form-data）。 */
    private boolean consumesMultipart(String endpoint) {
        if (multipartEndpoints.isEmpty()) {
            for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
                if (!entry.getValue().getBeanType().getPackageName().startsWith("cn.sec.hn.lqedu")) {
                    continue;
                }
                boolean multipart = entry.getKey().getConsumesCondition().getConsumableMediaTypes().stream()
                        .anyMatch(MediaType.MULTIPART_FORM_DATA::includes);
                Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
                for (String pattern : entry.getKey().getPatternValues()) {
                    if (methods.isEmpty()) {
                        multipartEndpoints.put("GET " + pattern, multipart);
                    } else {
                        for (RequestMethod method : methods) {
                            multipartEndpoints.put(method.name() + " " + pattern, multipart);
                        }
                    }
                }
            }
        }
        return Boolean.TRUE.equals(multipartEndpoints.get(endpoint));
    }

    private String token(Role role) {
        return tokenCache.computeIfAbsent(role, key -> tokenService
                .issuePair(key.id(), "matrix-" + key.name(), List.of(key.name()), "device-1")
                .accessToken());
    }

    private Map<String, String> discoverPolicies() {
        Map<String, String> discovered = new LinkedHashMap<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            if (!handler.getBeanType().getPackageName().startsWith("cn.sec.hn.lqedu")) {
                continue;
            }
            String policy = resolvePolicy(handler);
            Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
            for (String pattern : entry.getKey().getPatternValues()) {
                if (methods.isEmpty()) {
                    discovered.put("GET " + pattern, policy);
                } else {
                    for (RequestMethod method : methods) {
                        discovered.put(method.name() + " " + pattern, policy);
                    }
                }
            }
        }
        return discovered;
    }

    /** 方法级注解优先、缺省回落到类级；不同型注解同时存在时按 AND 组合（与拦截器口径一致）。 */
    private static String resolvePolicy(HandlerMethod handler) {
        List<String> parts = new ArrayList<>();
        RequireAnyRole anyRole = resolve(handler, RequireAnyRole.class);
        if (anyRole != null) {
            parts.add("RequireAnyRole(" + String.join(",", anyRole.value()) + ")");
        }
        RequireSelfOrAdmin selfOrAdmin = resolve(handler, RequireSelfOrAdmin.class);
        if (selfOrAdmin != null) {
            parts.add("RequireSelfOrAdmin(" + selfOrAdmin.value() + ")");
        }
        if (resolve(handler, RequireAuthenticated.class) != null) {
            parts.add("RequireAuthenticated");
        }
        if (resolve(handler, ServiceEndpoint.class) != null) {
            parts.add("ServiceEndpoint");
        }
        return parts.isEmpty() ? "UNCLASSIFIED" : String.join("&", parts);
    }

    private static <A extends java.lang.annotation.Annotation> A resolve(HandlerMethod handler, Class<A> type) {
        A methodLevel = handler.getMethodAnnotation(type);
        return methodLevel != null ? methodLevel : handler.getBeanType().getAnnotation(type);
    }

    private static Map<String, String> parsePinned(String table) {
        Map<String, String> pinned = new LinkedHashMap<>();
        for (String line : table.strip().split("\n")) {
            String[] parts = line.strip().split("\\|", 2);
            pinned.put(parts[0], parts[1]);
        }
        return pinned;
    }

    private static String materialize(String pattern, Map<String, UUID> overrides) {
        Matcher matcher = PATH_VARIABLE.matcher(pattern);
        StringBuilder result = new StringBuilder();
        while (matcher.find()) {
            String variable = matcher.group().substring(1, matcher.group().length() - 1);
            UUID override = overrides.get(variable);
            matcher.appendReplacement(result,
                    Matcher.quoteReplacement(override != null ? override.toString() : PROBE));
        }
        matcher.appendTail(result);
        return result.toString().replace("/**", "/" + PROBE);
    }

    private static String pathOf(String endpoint) {
        return endpoint.substring(endpoint.indexOf(' ') + 1);
    }

    private static boolean isPublic(String path) {
        return PUBLIC_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }
}
