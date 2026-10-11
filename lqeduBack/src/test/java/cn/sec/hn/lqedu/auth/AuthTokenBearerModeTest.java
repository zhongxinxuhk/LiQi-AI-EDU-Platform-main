package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.audit.AuditLogService;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.boot.test.context.SpringBootTest;
import org.springframework.boot.webmvc.test.autoconfigure.AutoConfigureMockMvc;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.test.context.bean.override.mockito.MockitoBean;
import org.springframework.test.web.servlet.MockMvc;

import java.util.List;
import java.util.UUID;

import static org.mockito.Mockito.when;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * bearer 模式（终态）：业务面只有令牌能过；服务账号（Basic）收窄到登录前系统端点
 * （{@code /api/admin/auth/**}，P0-2 子束 3 R1 决策）；旧身份头不是凭据。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "spring.security.user.password=bearer-mode-test-only",
        "lqedu.auth.mode=bearer",
        "lqedu.auth.jwt-secret=bearer-mode-test-secret-0123456789abcdef"
})
@AutoConfigureMockMvc
class AuthTokenBearerModeTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthTokenService tokenService;

    @MockitoBean
    private AuthSessionStateService authSessionStateService;

    @MockitoBean
    private AuditLogService auditLogService;

    private static final String SESSION_GUARD_BODY = """
            {"username":"probe","role":"student","deviceId":"device-1",
             "deviceLabel":"测试设备","replaceExisting":false}
            """;

    @BeforeEach
    void stubSessionGuard() {
        when(authSessionStateService.guardSingleDevice("probe", "student", "device-1", "测试设备", false))
                .thenReturn(new AuthSessionStateService.SessionGuardOutcome(true, null, null));
    }

    @Test
    void validTokenReachesBusinessEndpoint() throws Exception {
        String accessToken = tokenService.issuePair(USER_ID, "probe", List.of("student"), "device-1").accessToken();

        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SESSION_GUARD_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void basicServiceAccountIsScopedToSystemEndpoints() throws Exception {
        // R1 决策：登录页在建会话之前必须能调 session-guard / challenges，Basic 保留但只开这一面。
        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .with(httpBasic("admin", "bearer-mode-test-only"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SESSION_GUARD_BODY))
                .andExpect(status().isOk());
    }

    @Test
    void basicServiceAccountIsForbiddenOnBusinessEndpoints() throws Exception {
        // 业务面只认用户令牌：服务账号在 /api/admin/** 的其余路径一律 403（tokenPrincipalOnly）。
        mockMvc.perform(post("/api/admin/notifications")
                        .with(httpBasic("admin", "bearer-mode-test-only"))
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{}"))
                .andExpect(status().isForbidden());
    }

    @Test
    void missingTokenReturnsJson401EntryPoint() throws Exception {
        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SESSION_GUARD_BODY))
                .andExpect(status().isUnauthorized())
                .andExpect(jsonPath("$.message").value("未授权访问。"));
    }

    @Test
    void forgedActorHeadersAreNotCredentials() throws Exception {
        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .header("X-LQEDU-Actor-User-Id", USER_ID.toString())
                        .header("X-LQEDU-Actor-Role", "admin")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(SESSION_GUARD_BODY))
                .andExpect(status().isUnauthorized());
    }

    @Test
    void refreshFlowWorksWithoutAnyOtherCredential() throws Exception {
        AuthTokenPair pair = tokenService.issuePair(USER_ID, "probe", List.of("student"), "device-1");

        mockMvc.perform(post("/api/auth/token/refresh")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content("{\"refreshToken\":\"" + pair.refreshToken() + "\",\"deviceId\":\"device-1\"}"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.accessToken").isNotEmpty());
    }
}
