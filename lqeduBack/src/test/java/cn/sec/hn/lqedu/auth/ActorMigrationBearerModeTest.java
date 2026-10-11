package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.alert.AlertService;
import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.notification.NotificationSendRequest;
import cn.sec.hn.lqedu.notification.NotificationService;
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

import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyBoolean;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * bearer 模式（终态）「信任切换」端到端验收（P0-2 子束 2）：令牌是 actor 的唯一来源，
 * 旧身份头连读都不读 —— 伪造头既不能改写业务参数，也不能污染审计，更不能凭空获得教师语义。
 *
 * <p>与 {@code ActorMigrationDualModeTest} 的分工：dual 证「令牌优先 + 旧路径兼容」，
 * bearer 证「旧头被彻底踢出读取路径」。未经认证的伪造头请求被安全链 401 拦截的行为
 * 已由 {@code AuthTokenBearerModeTest} 钉死，这里只覆盖「带合法令牌 + 伪造头」的混合场景；
 * 子束 3 起这些用例同时证明方法级授权按令牌角色生效（学生令牌压不过 admin/teacher 策略）。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "spring.security.user.password=actor-migration-bearer-test-only",
        "lqedu.auth.mode=bearer",
        "lqedu.auth.jwt-secret=actor-migration-bearer-secret-0123456789abcdef"
})
@AutoConfigureMockMvc
class ActorMigrationBearerModeTest {

    private static final UUID TOKEN_USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final UUID FORGED_USER_ID = UUID.fromString("33333333-3333-3333-3333-333333333333");
    private static final UUID ALERT_ID = UUID.fromString("44444444-4444-4444-4444-444444444444");
    private static final String ALERT_PATH = "/api/admin/alerts/" + ALERT_ID + "/acknowledge";
    private static final String NOTIFICATION_PATH = "/api/admin/notifications";
    private static final String NOTIFICATION_BODY = "{\"title\":\"迁移验收\"}";

    @Autowired
    private MockMvc mockMvc;

    @Autowired
    private AuthTokenService tokenService;

    @MockitoBean
    private AlertService alertService;

    @MockitoBean
    private NotificationService notificationService;

    @MockitoBean
    private AuthSessionStateService authSessionStateService;

    @MockitoBean
    private AuditLogService auditLogService;

    /** 令牌是唯一 actor 来源：伪造旧头不能进业务参数，也不能出现在审计字段里（admin 令牌过 admin 策略）。 */
    @Test
    void tokenActorIsTheOnlyActorEvenWithForgedLegacyHeaders() throws Exception {
        String accessToken = tokenService.issuePair(TOKEN_USER_ID, "probe", List.of("admin"), "device-1")
                .accessToken();

        mockMvc.perform(post(ALERT_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .header("X-LQEDU-Actor-User-Id", FORGED_USER_ID.toString())
                        .header("X-LQEDU-Actor-Role", "admin"))
                .andExpect(status().isOk());

        verify(alertService).acknowledge(TOKEN_USER_ID, ALERT_ID);
        verify(auditLogService, never()).recordOperation(
                eq(FORGED_USER_ID), any(), any(), any(), any(), any(), anyInt(), any(), any(), any());
        verify(auditLogService).recordOperation(
                eq(TOKEN_USER_ID), eq("admin"), any(), any(), eq("POST"),
                eq(ALERT_PATH), anyInt(), any(), any(), any());
    }

    /** 伪造 teacher 旧头不能获得教师语义：方法级授权只看令牌角色集合，学生令牌直接 403。 */
    @Test
    void forgedTeacherRoleHeaderCannotGrantTeacherSemantics() throws Exception {
        String accessToken = tokenService.issuePair(TOKEN_USER_ID, "probe", List.of("student"), "device-1")
                .accessToken();

        mockMvc.perform(post(NOTIFICATION_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .header("X-LQEDU-Actor-User-Id", FORGED_USER_ID.toString())
                        .header("X-LQEDU-Actor-Role", "teacher")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NOTIFICATION_BODY))
                .andExpect(status().isForbidden());

        verify(notificationService, never()).sendNotification(
                any(), any(NotificationSendRequest.class), anyBoolean());
    }

    /** 迁移不能误伤正当流程：teacher 令牌在没有任何旧头时照常获得教师语义。 */
    @Test
    void teacherTokenRoleWorksWithoutAnyLegacyHeader() throws Exception {
        String accessToken = tokenService.issuePair(TOKEN_USER_ID, "probe", List.of("Teacher"), "device-1")
                .accessToken();

        mockMvc.perform(post(NOTIFICATION_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NOTIFICATION_BODY))
                .andExpect(status().isOk());

        verify(notificationService).sendNotification(
                eq(TOKEN_USER_ID), any(NotificationSendRequest.class), eq(true));
    }
}
