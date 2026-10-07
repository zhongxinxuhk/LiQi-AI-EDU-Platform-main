package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiExceptionHandler;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 登录会话状态接口 HTTP 层测试（P1-12 复盘补测）。
 *
 * <p>为什么需要它：集成测试 {@link AuthSessionStateDbIT} 直连 Service（真实 PG、覆盖 SQL 语义），
 * 浏览器冒烟对的是假后端 —— BFF 依赖的 HTTP 契约（字段名 / 状态码 / OffsetDateTime 反序列化）
 * 此前没有任何测试锁定。这里用 standalone MockMvc 把契约钉住：
 * ① 挑战登记返回 204 空体；② 消费未命中返回 404；③ 守卫放行 200 {"ok":true} / 冲突 409
 * （只回 code + 占用事实，文案由前端 BFF 生成）。
 */
class AuthStateControllerTest {

    private final AuthSessionStateService service = mock(AuthSessionStateService.class);
    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        mockMvc = MockMvcBuilders.standaloneSetup(new AuthStateController(service))
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    @Test
    void createChallenge_bindsIsoOffsetDateTimeAndReturns204() throws Exception {
        mockMvc.perform(post("/api/admin/auth/challenges")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"challengeId":"0123456789abcdef0123456789abcdef",
                                 "nonce":"fedcba9876543210fedcba9876543210",
                                 "role":"student",
                                 "expiresAt":"2026-10-07T08:02:00Z"}
                                """))
                .andExpect(status().isNoContent());

        verify(service).createChallenge(
                "0123456789abcdef0123456789abcdef",
                "fedcba9876543210fedcba9876543210",
                "student",
                OffsetDateTime.parse("2026-10-07T08:02:00Z"));
    }

    @Test
    void createChallenge_missingBodyReturns400() throws Exception {
        mockMvc.perform(post("/api/admin/auth/challenges").contentType(APPLICATION_JSON))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("缺少请求体。"));
    }

    @Test
    void consumeChallenge_hitReturnsNonceAndRole() throws Exception {
        when(service.consumeChallenge("abc"))
                .thenReturn(Optional.of(new AuthSessionStateService.ConsumedChallenge("n1", "teacher")));

        mockMvc.perform(post("/api/admin/auth/challenges/abc/consume"))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.nonce").value("n1"))
                .andExpect(jsonPath("$.role").value("teacher"));
    }

    @Test
    void consumeChallenge_missReturns404() throws Exception {
        when(service.consumeChallenge("missing")).thenReturn(Optional.empty());

        mockMvc.perform(post("/api/admin/auth/challenges/missing/consume"))
                .andExpect(status().isNotFound())
                .andExpect(jsonPath("$.message").value("挑战不存在或已过期。"));
    }

    @Test
    void guard_allowedReturnsOkTrue() throws Exception {
        when(service.guardSingleDevice("stu-01", "student", "dev-a", "Chrome / Win32", false))
                .thenReturn(AuthSessionStateService.SessionGuardOutcome.permit());

        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"username":"stu-01","role":"student","deviceId":"dev-a",
                                 "deviceLabel":"Chrome / Win32","replaceExisting":false}
                                """))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.ok").value(true));
    }

    @Test
    void guard_conflictReturns409WithOccupantFacts() throws Exception {
        OffsetDateTime lastSeen = OffsetDateTime.parse("2026-10-07T06:30:00Z");
        when(service.guardSingleDevice("stu-01", "student", "dev-b", "Edge / Win10", false))
                .thenReturn(AuthSessionStateService.SessionGuardOutcome.conflict("Chrome / Win32", lastSeen));

        mockMvc.perform(post("/api/admin/auth/session-guard")
                        .contentType(APPLICATION_JSON)
                        .content("""
                                {"username":"stu-01","role":"student","deviceId":"dev-b",
                                 "deviceLabel":"Edge / Win10","replaceExisting":false}
                                """))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.code").value("SESSION_CONFLICT"))
                .andExpect(jsonPath("$.deviceLabel").value("Chrome / Win32"))
                .andExpect(jsonPath("$.lastSeenAt").value("2026-10-07T06:30:00Z"));
    }
}
