package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.audit.AuditLogService;
import cn.sec.hn.lqedu.auth.AuthTokenAugmentor;
import cn.sec.hn.lqedu.auth.AuthTokenService;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;
import org.springframework.test.web.servlet.MockMvc;
import org.springframework.test.web.servlet.setup.MockMvcBuilders;

import java.nio.charset.StandardCharsets;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.hamcrest.Matchers.containsString;
import static org.hamcrest.Matchers.not;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;
import static org.springframework.http.MediaType.APPLICATION_JSON;
import static org.springframework.test.web.servlet.request.MockMvcRequestBuilders.post;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.content;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.jsonPath;
import static org.springframework.test.web.servlet.result.MockMvcResultMatchers.status;

/**
 * 注册链路防用户枚举 HTTP 契约测试（P1-3）。
 *
 * <p>为什么需要它：枚举修复的价值全部体现在「未认证调用方能观测到什么」上 ——
 * 状态码 / 响应体 / 限流拒绝文案。这里用 standalone MockMvc（真实 Controller +
 * 真实 EmailVerificationService / IamService，仅 Repository 与 SMTP 打桩）
 * 把修复前的 409「该邮箱已注册。」钉死为回归：已注册与未注册邮箱的发码响应
 * 必须逐字段一致；无有效验证码时 register 也不再泄露用户名占位。
 */
class IamRegisterEmailCodeEnumerationTest {

    private static final String TAKEN_EMAIL = "taken@example.com";
    private static final String FRESH_EMAIL = "fresh@example.com";

    private final IamRepository repository = mock(IamRepository.class);
    private final SmtpMailService smtpMailService = mock(SmtpMailService.class);
    private final EmailVerificationService emailVerificationService = new EmailVerificationService(repository, smtpMailService);
    private final IamService iamService = new IamService(
            repository, mock(PasswordHashService.class), emailVerificationService, mock(TwoFactorService.class));

    private MockMvc mockMvc;

    @BeforeEach
    void setUp() {
        IamController controller = new IamController(
                iamService,
                mock(FeishuService.class),
                mock(TodayCampusService.class),
                smtpMailService,
                emailVerificationService,
                mock(AuditLogService.class),
                tokenAugmentor());
        mockMvc = MockMvcBuilders.standaloneSetup(controller)
                .setControllerAdvice(new ApiExceptionHandler())
                .build();
    }

    /** 令牌附加器（本测试只锁枚举面，不触达令牌逻辑）：用强密钥装配，满足终态启动校验。 */
    private static AuthTokenAugmentor tokenAugmentor() {
        ObjectMapper objectMapper = new ObjectMapper();
        return new AuthTokenAugmentor(
                new AuthTokenService("iam-register-enumeration-test-secret-0123456789", 1800, 604800,
                        objectMapper),
                objectMapper);
    }

    @Test
    void registeredEmailSendReturns200WithTheSameContractAndNoDisclosure() throws Exception {
        when(repository.findUserByEmail(TAKEN_EMAIL)).thenReturn(Optional.of(user(TAKEN_EMAIL)));

        mockMvc.perform(post("/api/auth/register/email-code")
                        .contentType(APPLICATION_JSON)
                        .content(emailCodeBody(TAKEN_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"success":true,"email":"taken@example.com","expiresInSeconds":600,"cooldownSeconds":60}
                        """))
                .andExpect(content().string(not(containsString("已注册"))));

        verify(smtpMailService).sendEmailAlreadyRegisteredNotice(TAKEN_EMAIL);
        verify(smtpMailService, never()).sendVerificationCode(anyString(), anyString(), anyInt());
    }

    @Test
    void unregisteredEmailSendKeepsTheSameContract() throws Exception {
        mockMvc.perform(post("/api/auth/register/email-code")
                        .contentType(APPLICATION_JSON)
                        .content(emailCodeBody(FRESH_EMAIL)))
                .andExpect(status().isOk())
                .andExpect(content().json("""
                        {"success":true,"email":"fresh@example.com","expiresInSeconds":600,"cooldownSeconds":60}
                        """));

        verify(smtpMailService).sendVerificationCode(eq(FRESH_EMAIL), anyString(), eq(10));
        verify(smtpMailService, never()).sendEmailAlreadyRegisteredNotice(anyString());
    }

    @Test
    void cooldownRejectionIsByteIdenticalForBothEmails() throws Exception {
        when(repository.existsRecentEmailVerification(TAKEN_EMAIL, "register", 60)).thenReturn(true);
        when(repository.existsRecentEmailVerification(FRESH_EMAIL, "register", 60)).thenReturn(true);

        String takenBody = mockMvc.perform(post("/api/auth/register/email-code")
                        .contentType(APPLICATION_JSON)
                        .content(emailCodeBody(TAKEN_EMAIL)))
                .andExpect(status().isTooManyRequests())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);
        String freshBody = mockMvc.perform(post("/api/auth/register/email-code")
                        .contentType(APPLICATION_JSON)
                        .content(emailCodeBody(FRESH_EMAIL)))
                .andExpect(status().isTooManyRequests())
                .andReturn().getResponse().getContentAsString(StandardCharsets.UTF_8);

        assertThat(takenBody).isEqualTo(freshBody).contains("验证码发送过于频繁");
    }

    @Test
    void registerWithUnusableCodeNoLongerRevealsUsernameOccupancy() throws Exception {
        when(repository.findUserByUsername("taken-name")).thenReturn(Optional.of(user("other@example.com")));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(registerBody(FRESH_EMAIL, "000000", "taken-name")))
                .andExpect(status().isBadRequest())
                .andExpect(jsonPath("$.message").value("邮箱验证码无效或已过期。"))
                .andExpect(content().string(not(containsString("账号已存在"))));

        // 修复前用户名占位检查在验证码校验之前：无码即可触发 409，现必须先过验证码。
        verify(repository, never()).findUserByUsername(anyString());
    }

    @Test
    void registerWithValidCodeAndTakenUsernameStillReportsConflict() throws Exception {
        mockMvc.perform(post("/api/auth/register/email-code")
                        .contentType(APPLICATION_JSON)
                        .content(emailCodeBody(FRESH_EMAIL)))
                .andExpect(status().isOk());

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(smtpMailService).sendVerificationCode(eq(FRESH_EMAIL), codeCaptor.capture(), eq(10));
        ArgumentCaptor<String> hashCaptor = ArgumentCaptor.forClass(String.class);
        ArgumentCaptor<String> saltCaptor = ArgumentCaptor.forClass(String.class);
        verify(repository).createEmailVerificationCode(
                eq(FRESH_EMAIL), eq("register"), hashCaptor.capture(), saltCaptor.capture(), any(OffsetDateTime.class));

        UUID recordId = UUID.randomUUID();
        when(repository.findLatestUsableEmailVerification(FRESH_EMAIL, "register")).thenReturn(Optional.of(
                new EmailVerificationRecord(recordId, FRESH_EMAIL, "register",
                        hashCaptor.getValue(), saltCaptor.getValue(), 0,
                        OffsetDateTime.now(), OffsetDateTime.now().plusMinutes(10), null)));
        when(repository.findUserByUsername("taken-name")).thenReturn(Optional.of(user("other@example.com")));

        mockMvc.perform(post("/api/auth/register")
                        .contentType(APPLICATION_JSON)
                        .content(registerBody(FRESH_EMAIL, codeCaptor.getValue(), "taken-name")))
                .andExpect(status().isConflict())
                .andExpect(jsonPath("$.message").value("账号已存在。"));

        // 代价与并发下 DuplicateKeyException 的既有口径一致：冲突判定时验证码已被消费。
        verify(repository).consumeEmailVerificationCode(recordId);
    }

    private static String emailCodeBody(String email) {
        return """
                {"email":"%s"}
                """.formatted(email);
    }

    private static String registerBody(String email, String emailCode, String username) {
        return """
                {"email":"%s","emailCode":"%s","username":"%s","role":"student"}
                """.formatted(email, emailCode, username);
    }

    private static UserRecord user(String email) {
        return new UserRecord(UUID.randomUUID(), email, null, null, null, null,
                null, null, null, null, email, null, "ACTIVE");
    }
}
