package cn.sec.hn.lqedu.security;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.auth.AuthSessionStateService;
import cn.sec.hn.lqedu.iam.AuthRole;
import jakarta.servlet.http.HttpServletResponse;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpMethod;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.web.bind.annotation.RequestMethod;
import org.springframework.web.method.HandlerMethod;
import org.springframework.web.servlet.mvc.method.RequestMappingInfo;
import org.springframework.web.servlet.mvc.method.annotation.RequestMappingHandlerMapping;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.TreeSet;
import java.util.regex.Pattern;

import static org.assertj.core.api.Assertions.assertThat;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.user;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.request;

/**
 * 全端点「未认证扫描」：把 SecurityConfig 的 permitAll 白名单从配置事实变成可执行断言。
 *
 * <p>为什么需要它：白名单是字符串匹配，而既有 Controller 测试大多走 standalone MockMvc
 * （不穿安全链），「默认放行」或「误放行」不会被任何用例发现。本测试启动完整上下文，
 * 从 RequestMappingHandlerMapping 动态枚举本项目全部对外端点，逐个以无凭据发起真实请求：
 * ① 白名单外一律 401 —— 安全链必须在 DispatcherServlet 之前拒绝，既不放行到业务代码，
 *    也就不存在 5xx；② 白名单面被显式钉死（见 publicSurfaceIsPinned），
 * 新增 /api/auth/** 端点会触发失败，迫使改动经过安全评审而非被通配符静默放行。
 * ③ 带凭据矩阵：已认证的非管理员主体（teacher / student）在全部守卫端点一律 403 ——
 *    401 只证明「门在业务前就关」，403 才证明「门只对 BACKEND_ADMIN 开」。
 *
 * <p>为什么不请求白名单端点：它们会真正执行到业务逻辑（登录 / 注册 / 回调），依赖 PG 与
 * 外部服务，在无库的测试环境里断言「可达」只会引入环境依赖；白名单端点行为由各自单测覆盖，
 * 本测试只负责「门」的纪律。
 *
 * <p>路径变量（如 {teacherId}）与通配段（/**）统一替换为固定样本值；401 发生在路由之前，
 * 样本值不需要真实存在。
 */
@SpringBootTest(properties = {
        "lqedu.exams.auto-submit-enabled=false",
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "spring.security.user.password=endpoint-auth-scan-test-only",
        "lqedu.auth.jwt-secret=endpoint-auth-scan-test-secret-0123456789"
})
@AutoConfigureMockMvc
class EndpointAuthScanTest {

    /** 扫描下界：33 个 Controller、184 条端点（2026-10-09 实测，零重复组合）。低于此数说明枚举失效，测试不允许静默空转。 */
    private static final int MIN_GUARDED_ENDPOINTS = 150;
    private static final int MIN_HANDLER_METHODS = 30;

    /** SecurityConfig 的 permitAll 口径（前缀匹配），与配置保持一致。 */
    private static final List<String> PUBLIC_PATH_PREFIXES = List.of(
            "/api/auth/",
            "/api/system/middleware/health"
    );

    /** 登录前系统端点（Basic 唯一可达面，R1）：任何已认证主体可达，不在 403 矩阵内。 */
    private static final List<String> SERVICE_PATH_PREFIXES = List.of("/api/admin/auth/");

    /** 白名单端点全集（method + path）：新增即需同步本清单，并复核放行依据。 */
    private static final Set<String> EXPECTED_PUBLIC_ENDPOINTS = Set.of(
            "GET /api/auth/health",
            "GET /api/system/middleware/health",
            "POST /api/auth/feishu/authorization",
            "POST /api/auth/feishu/callback",
            "POST /api/auth/password-login",
            "POST /api/auth/register",
            "POST /api/auth/register/email-code",
            "POST /api/auth/token/refresh",
            "POST /api/auth/today-campus/authorization",
            "POST /api/auth/today-campus/callback"
    );

    private static final Pattern PATH_VARIABLE = Pattern.compile("\\{[^}]+}");
    private static final String PROBE = "scan-probe";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private RequestMappingHandlerMapping handlerMapping;

    // 与 SecurityHeadersTest 相同的两个 PG 触达点打桩：保证完整上下文在本测试里的装配行为一致。
    @MockitoBean
    private AuthSessionStateService authSessionStateService;

    @MockitoBean
    private AuditLogService auditLogService;

    @Test
    void everyGuardedEndpointRejectsUnauthenticatedRequestsWith401() throws Exception {
        List<Endpoint> all = discoverEndpoints();
        assertThat(all)
                .as("整个 HTTP 面应位于 /api/ 之下，否则权限规则存在覆盖盲区")
                .allSatisfy(endpoint -> assertThat(endpoint.path()).startsWith("/api/"));

        List<Endpoint> guarded = all.stream().filter(endpoint -> !isPublic(endpoint.path())).toList();
        assertThat(guarded)
                .as("端点枚举疑似失效（预期不少于 %s 条），扫描测试不允许静默空转", MIN_GUARDED_ENDPOINTS)
                .hasSizeGreaterThanOrEqualTo(MIN_GUARDED_ENDPOINTS);
        assertThat(all.stream().map(Endpoint::handler).distinct().count())
                .as("处理器方法枚举疑似失效（预期不少于 %s 个）", MIN_HANDLER_METHODS)
                .isGreaterThanOrEqualTo(MIN_HANDLER_METHODS);

        List<String> violations = new ArrayList<>();
        for (Endpoint endpoint : guarded) {
            int status = mockMvc.perform(request(HttpMethod.valueOf(endpoint.method()), endpoint.path()))
                    .andReturn().getResponse().getStatus();
            if (status != HttpServletResponse.SC_UNAUTHORIZED) {
                violations.add("%s %s [%s] -> %s".formatted(endpoint.method(), endpoint.path(),
                        endpoint.handler(), status));
            }
        }

        assertThat(violations)
                .as("以下守卫端点未拒绝未认证请求（预期一律 401；5xx 说明业务代码被提前触达）")
                .isEmpty();
    }

    /**
     * 带凭据矩阵：已认证的「非管理员」主体（teacher / student，与 {@link AuthRole} 同源）在全部守卫端点一律 403。
     *
     * <p>与未认证扫描互补 —— 401 证明「门在业务之前就关」，403 才证明「业务面只对令牌 principal 开」。
     * 本用例用 spring-security-test 的 {@code user()} 注入「已认证但非令牌」的主体，穿真实安全链，
     * 钉住 authorization 规则本身；真实令牌的角色矩阵扫描由 {@code RoleMatrixBearerModeTest} 承担。
     *
     * <p>口径边界：凭据校验（Basic 账密）不在本用例内 —— 正例由 SecurityHeadersTest 的 httpBasic 200 覆盖，
     * 反例（无凭据）由 401 扫描覆盖；这里只判定「认证通过之后、仍进不了业务面」的一段。
     * 登录前系统端点（{@code /api/admin/auth/**}）对任何已认证主体开放，已显式排除
     * （其策略由 {@code RoleMatrixBearerModeTest} 钉死）。
     */
    @Test
    void nonAdminPrincipalsGetForbiddenOnEveryGuardedEndpoint() throws Exception {
        List<Endpoint> guarded = discoverEndpoints().stream()
                .filter(endpoint -> !isPublic(endpoint.path()))
                .filter(endpoint -> !isServiceEndpoint(endpoint.path()))
                .toList();
        assertThat(guarded)
                .as("端点枚举疑似失效（预期不少于 %s 条），扫描测试不允许静默空转", MIN_GUARDED_ENDPOINTS)
                .hasSizeGreaterThanOrEqualTo(MIN_GUARDED_ENDPOINTS);

        List<String> violations = new ArrayList<>();
        for (AuthRole role : List.of(AuthRole.teacher, AuthRole.student)) {
            for (Endpoint endpoint : guarded) {
                int status = mockMvc.perform(request(HttpMethod.valueOf(endpoint.method()), endpoint.path())
                                .with(user("scan-" + role.name()).roles(role.name())))
                        .andReturn().getResponse().getStatus();
                if (status != HttpServletResponse.SC_FORBIDDEN) {
                    violations.add("[%s] %s %s [%s] -> %s".formatted(role, endpoint.method(), endpoint.path(),
                            endpoint.handler(), status));
                }
            }
        }

        assertThat(violations)
                .as("以下端点对非管理员角色未返回 403（401 = 主体未被认证；2xx/5xx = 越权放行或误触业务代码）")
                .isEmpty();
    }

    @Test
    void publicSurfaceIsPinned() {
        Set<String> discovered = new TreeSet<>();
        for (Endpoint endpoint : discoverEndpoints()) {
            if (isPublic(endpoint.path())) {
                discovered.add(endpoint.method() + " " + endpoint.path());
            }
        }

        assertThat(discovered)
                .as("白名单面已变化：确属预期的公开端点请更新 EXPECTED_PUBLIC_ENDPOINTS，并复核是否应挂到更窄的路径")
                .isEqualTo(new TreeSet<>(EXPECTED_PUBLIC_ENDPOINTS));
    }

    private List<Endpoint> discoverEndpoints() {
        List<Endpoint> endpoints = new ArrayList<>();
        for (Map.Entry<RequestMappingInfo, HandlerMethod> entry : handlerMapping.getHandlerMethods().entrySet()) {
            HandlerMethod handler = entry.getValue();
            if (!handler.getBeanType().getPackageName().startsWith("cn.sec.hn.lqedu")) {
                continue;
            }
            Set<RequestMethod> methods = entry.getKey().getMethodsCondition().getMethods();
            for (String pattern : entry.getKey().getPatternValues()) {
                String path = materialize(pattern);
                String handlerName = handler.getBeanType().getSimpleName() + "#" + handler.getMethod().getName();
                if (methods.isEmpty()) {
                    endpoints.add(new Endpoint(HttpMethod.GET.name(), path, handlerName));
                } else {
                    methods.forEach(method -> endpoints.add(new Endpoint(method.name(), path, handlerName)));
                }
            }
        }
        return endpoints;
    }

    private static String materialize(String pattern) {
        return PATH_VARIABLE.matcher(pattern).replaceAll(PROBE)
                .replace("/**", "/" + PROBE);
    }

    private static boolean isPublic(String path) {
        return PUBLIC_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private static boolean isServiceEndpoint(String path) {
        return SERVICE_PATH_PREFIXES.stream().anyMatch(path::startsWith);
    }

    private record Endpoint(String method, String path, String handler) {
    }
}
