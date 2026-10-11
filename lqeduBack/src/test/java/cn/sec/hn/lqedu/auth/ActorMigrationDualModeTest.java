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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.springframework.security.test.web.servlet.request.SecurityMockMvcRequestPostProcessors.httpBasic;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * dual 模式「信任切换」端到端验收（P0-2 子束 2）。
 *
 * <p>探针选择：`POST /api/admin/alerts/{id}/acknowledge`（ActorUserId 透传业务）+
 * `POST /api/admin/notifications`（ActorUserId + hasRole 教师语义）；业务依赖全部打桩，
 * 断言落在「业务方法实际收到的 actor 参数」与「审计拦截器实际提交的 actor 字段」上 ——
 * 这正是「信任切换是否发生」的直接证据，而不是间接的状态码。
 *
 * <p>覆盖三个口径：
 * ① 带令牌时，即使伪造旧头，业务与审计拿到的都是令牌身份（令牌优先）；
 * ② 无令牌的 Basic 旧路径，旧头仍是 actor 来源（过渡期兼容，与改造前逐字一致）；
 * ③ 旧头角色（单值等值、不区分大小写）仍能驱动教师语义 —— 直到子束 4 删除旧头。
 * 子束 3 起，带令牌的请求还要过方法级授权（alerts = admin、notifications = teacher），
 * 无令牌的 Basic 过渡路径（② ③）不受影响 —— 决策见立项报告 §五·补 §2。
 */
@SpringBootTest(properties = {
        "lqedu.middleware.verify-on-startup=false",
        "lqedu.security.credential-check.enabled=false",
        "spring.flyway.enabled=false",
        "spring.security.user.password=actor-migration-dual-test-only",
        "lqedu.auth.mode=dual",
        "lqedu.auth.jwt-secret=actor-migration-dual-secret-0123456789abcdef"
})
@AutoConfigureMockMvc
class ActorMigrationDualModeTest {

    private static final String BASIC_PASSWORD = "actor-migration-dual-test-only";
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

    /** ① 令牌优先：伪造旧头（包括 admin 角色）不能改写业务 actor，也不能污染审计（admin 令牌过 admin 策略）。 */
    @Test
    void tokenActorWinsOverForgedLegacyHeadersForBusinessAndAudit() throws Exception {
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

    /** ② 无令牌的 Basic 旧路径：旧头仍生效（过渡兼容），审计同样记录旧头身份。 */
    @Test
    void basicRequestsWithoutTokenStillUseLegacyHeadersDuringTransition() throws Exception {
        mockMvc.perform(post(ALERT_PATH)
                        .with(httpBasic("admin", BASIC_PASSWORD))
                        .header("X-LQEDU-Actor-User-Id", FORGED_USER_ID.toString())
                        .header("X-LQEDU-Actor-Role", "admin"))
                .andExpect(status().isOk());

        verify(alertService).acknowledge(FORGED_USER_ID, ALERT_ID);
        verify(auditLogService).recordOperation(
                eq(FORGED_USER_ID), eq("admin"), any(), any(), eq("POST"),
                eq(ALERT_PATH), anyInt(), any(), any(), any());
    }

    /** ③ 旧头教师语义：单值等值 + 不区分大小写，与改造前逐字一致。 */
    @Test
    void legacyTeacherRoleHeaderStillDrivesNotificationSemanticsWithoutToken() throws Exception {
        mockMvc.perform(post(NOTIFICATION_PATH)
                        .with(httpBasic("admin", BASIC_PASSWORD))
                        .header("X-LQEDU-Actor-User-Id", FORGED_USER_ID.toString())
                        .header("X-LQEDU-Actor-Role", "Teacher")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NOTIFICATION_BODY))
                .andExpect(status().isOk())
                .andExpect(jsonPath("$.sentCount").value(0));

        verify(notificationService).sendNotification(
                eq(FORGED_USER_ID), any(NotificationSendRequest.class), eq(true));
    }

    /** ④ 令牌角色集合才是教师判定依据：伪造的旧头角色（student）不能改写令牌 teacher。 */
    @Test
    void tokenRoleSetDrivesTeacherSemanticsOverForgedHeader() throws Exception {
        String accessToken = tokenService.issuePair(TOKEN_USER_ID, "probe", List.of("teacher"), "device-1")
                .accessToken();

        mockMvc.perform(post(NOTIFICATION_PATH)
                        .header(HttpHeaders.AUTHORIZATION, "Bearer " + accessToken)
                        .header("X-LQEDU-Actor-User-Id", FORGED_USER_ID.toString())
                        .header("X-LQEDU-Actor-Role", "student")
                        .contentType(MediaType.APPLICATION_JSON)
                        .content(NOTIFICATION_BODY))
                .andExpect(status().isOk());

        verify(notificationService).sendNotification(
                eq(TOKEN_USER_ID), any(NotificationSendRequest.class), eq(true));
    }
}
