package cn.sec.hn.lqedu.config;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.auth.AuthSessionStateService;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.get;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.options;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.header;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * P1-2 安全响应头收口测试（真实安全链 + MockMvc 集成）。
 *
 * <p>为什么需要它：既有的 Controller 测试都是 standalone MockMvc（不经过 SecurityConfig），
 * 响应头是全局过滤器行为，只有在请求真正穿过安全链时才能锁定。本测试覆盖：
 * ① 未认证 401 仍带齐四件套（CSP / Referrer-Policy / X-Frame-Options / HSTS）；
 * ② 认证成功的 200 同样带齐；
 * ③ HSTS 不依赖「请求是否被标记为 HTTPS」—— 线上 TLS 由入口网关终结，
 * 到达应用的请求 isSecure() 恒为 false，沿用默认 secure-only 匹配器会静默不出头；
 * ④ CORS 预检回显白名单来源，但不回 Access-Control-Allow-Credentials ——
 * 浏览器不直连后端（一律经 BFF），不存在合法的带凭据跨源场景。
 */
@SpringBootTest(properties = {
        "lqedu.exams.auto-submit-enabled=false",
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "spring.security.user.password=security-headers-test-only",
        "lqedu.auth.jwt-secret=security-headers-test-secret-0123456789"
})
@AutoConfigureMockMvc
class SecurityHeadersTest {

    private static final String CSP_VALUE =
            "default-src 'none'; frame-ancestors 'none'; base-uri 'none'; form-action 'none'";
    private static final String HSTS_VALUE = "max-age=31536000 ; includeSubDomains";

    @Autowired
    private MockMvc mockMvc;

    // 完整上下文启动需要这两个 Bean 的装配，但它们的真实实现会触达 PG（挑战存储 / 审计写入）；
    // 本测试只锁定 HTTP 响应头，业务与审计用桩替换。
    @MockitoBean
    private AuthSessionStateService authSessionStateService;

    @MockitoBean
    private AuditLogService auditLogService;

    @Test
    void unauthenticated401StillCarriesSecurityHeaders() throws Exception {
        mockMvc.perform(get("/api/admin/security-headers-probe"))
                .andExpect(status().isUnauthorized())
                .andExpect(header().string("Content-Security-Policy", CSP_VALUE))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Strict-Transport-Security", HSTS_VALUE));
    }

    @Test
    void authorized200CarriesSecurityHeaders() throws Exception {
        when(authSessionStateService.guardSingleDevice("headers-probe", "student", "device-1", "测试设备", false))
                .thenReturn(new AuthSessionStateService.SessionGuardOutcome(true, null, null));

        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .with(httpBasic("admin", "security-headers-test-only"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("""
                                {"username":"headers-probe","role":"student",
                                 "deviceId":"device-1","deviceLabel":"测试设备","replaceExisting":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true))
                .andExpect(header().string("Content-Security-Policy", CSP_VALUE))
                .andExpect(header().string("Referrer-Policy", "no-referrer"))
                .andExpect(header().string("X-Frame-Options", "DENY"))
                .andExpect(header().string("Strict-Transport-Security", HSTS_VALUE));
    }

    @Test
    void hstsAppliesToPlainAndSecureRequestsAlike() throws Exception {
        // 普通请求（HTTP 语义）：默认 secure-only 匹配器会跳过，这里必须出。
        mockMvc.perform(get("/api/admin/security-headers-probe"))
                .andExpect(header().string("Strict-Transport-Security", HSTS_VALUE));

        // 被标记为 HTTPS 的请求（等价于网关转发头已生效）行为一致。
        mockMvc.perform(get("/api/admin/security-headers-probe").secure(true))
                .andExpect(header().string("Strict-Transport-Security", HSTS_VALUE));
    }

    @Test
    void corsPreflightEchoesWhitelistedOriginWithoutCredentials() throws Exception {
        mockMvc.perform(options("/api/admin/auth/session-guard")
                        .header(HttpHeaders.ORIGIN, "http://localhost:3000")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_METHOD, "POST")
                        .header(HttpHeaders.ACCESS_CONTROL_REQUEST_HEADERS, "Authorization,Content-Type"))
                .andExpect(status().isOk())
                .andExpect(header().string(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN, "http://localhost:3000"))
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_CREDENTIALS));
    }

    @Test
    void corsDoesNotEchoUnlistedOrigin() throws Exception {
        // 非白名单来源：安全链中的 CorsFilter 直接 403（Invalid CORS request），
        // 既不回 Access-Control-Allow-Origin，也不放行到业务侧；安全头依旧齐全。
        mockMvc.perform(get("/api/admin/security-headers-probe")
                        .header(HttpHeaders.ORIGIN, "https://evil.example"))
                .andExpect(status().isForbidden())
                .andExpect(header().doesNotExist(HttpHeaders.ACCESS_CONTROL_ALLOW_ORIGIN))
                .andExpect(header().string("Content-Security-Policy", CSP_VALUE));
    }
}
