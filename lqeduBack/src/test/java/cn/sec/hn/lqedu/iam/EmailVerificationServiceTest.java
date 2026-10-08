package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 注册发码防用户枚举单元测试（P1-3）。
 *
 * <p>为什么需要它：修复前已注册邮箱会收到 409「该邮箱已注册。」—— 未认证接口的响应差异
 * 就是枚举信号。这里在 mock 层锁定「恒定行为」契约：已注册与未注册邮箱在
 * ① 响应体 ② 限流拒绝 ③ 落库记录 ④ 邮件失败面 四个观测面必须不可区分；
 * 唯一允许的差异是邮件正文（提醒 vs 验证码）—— 它只有邮箱主人收得到。
 * 真实 SQL 语义（记录落库 / 冷却窗口 / 一次性消费）由 {@link EmailVerificationDbIT} 覆盖。
 */
@ExtendWith(MockitoExtension.class)
class EmailVerificationServiceTest {

    private static final String TAKEN_EMAIL = "taken@example.com";
    private static final String FRESH_EMAIL = "fresh@example.com";

    @Mock
    private IamRepository repository;

    @Mock
    private SmtpMailService smtpMailService;

    @InjectMocks
    private EmailVerificationService service;

    @Test
    void registeredEmailReturnsSameResponseShapeAsUnregistered() {
        when(repository.findUserByEmail(TAKEN_EMAIL)).thenReturn(Optional.of(user(TAKEN_EMAIL)));

        EmailVerificationCodeResponse taken = service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL));
        EmailVerificationCodeResponse fresh = service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL));

        assertThat(taken.success()).isTrue();
        assertThat(fresh.success()).isTrue();
        assertThat(taken.expiresInSeconds()).isEqualTo(fresh.expiresInSeconds()).isEqualTo(600);
        assertThat(taken.cooldownSeconds()).isEqualTo(fresh.cooldownSeconds()).isEqualTo(60);
        assertThat(taken.email()).isEqualTo(TAKEN_EMAIL);
        assertThat(fresh.email()).isEqualTo(FRESH_EMAIL);
    }

    @Test
    void registeredEmailReceivesNoticeInsteadOfCodeAndStillStoresRecord() {
        when(repository.findUserByEmail(TAKEN_EMAIL)).thenReturn(Optional.of(user(TAKEN_EMAIL)));

        service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL));

        verify(smtpMailService).sendEmailAlreadyRegisteredNotice(TAKEN_EMAIL);
        verify(smtpMailService, never()).sendVerificationCode(anyString(), anyString(), anyInt());
        // 记录照常落库：限流窗口与 register 的验证码校验分支在两条路径上不可区分；
        // 已注册邮箱的验证码是从未寄出的随机值（哈希后才落库），无人可用它完成注册。
        verify(repository).createEmailVerificationCode(
                eq(TAKEN_EMAIL), eq("register"), anyString(), anyString(), any(OffsetDateTime.class));
    }

    @Test
    void unregisteredEmailStillReceivesDeliverableSixDigitCode() {
        service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL));

        ArgumentCaptor<String> codeCaptor = ArgumentCaptor.forClass(String.class);
        verify(smtpMailService).sendVerificationCode(eq(FRESH_EMAIL), codeCaptor.capture(), eq(10));
        assertThat(codeCaptor.getValue()).hasSize(6).containsOnlyDigits();
        verify(smtpMailService, never()).sendEmailAlreadyRegisteredNotice(anyString());
        verify(repository).createEmailVerificationCode(
                eq(FRESH_EMAIL), eq("register"), anyString(), anyString(), any(OffsetDateTime.class));
    }

    @Test
    void generatedCodeMatchesStoredRecordAndVerifiesExactlyOnce() {
        service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL));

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

        service.verifyRegistrationCode(FRESH_EMAIL, codeCaptor.getValue());

        verify(repository).consumeEmailVerificationCode(recordId);
    }

    @Test
    void cooldownAppliesIdenticallyToRegisteredAndUnregisteredEmails() {
        when(repository.existsRecentEmailVerification(TAKEN_EMAIL, "register", 60)).thenReturn(true);
        when(repository.existsRecentEmailVerification(FRESH_EMAIL, "register", 60)).thenReturn(true);

        ApiException taken = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL)), ApiException.class);
        ApiException fresh = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL)), ApiException.class);

        assertThat(taken.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(taken.getMessage()).isEqualTo(fresh.getMessage());
        // 限流在任何邮件 / 落库动作之前拒绝：两条路径都不产生副作用。
        verify(smtpMailService, never()).sendVerificationCode(anyString(), anyString(), anyInt());
        verify(smtpMailService, never()).sendEmailAlreadyRegisteredNotice(anyString());
        verify(repository, never()).createEmailVerificationCode(
                anyString(), anyString(), anyString(), anyString(), any(OffsetDateTime.class));
    }

    @Test
    void hourlyLimitAppliesIdenticallyToRegisteredAndUnregisteredEmails() {
        when(repository.countRecentEmailVerification(TAKEN_EMAIL, "register", 3600)).thenReturn(5L);
        when(repository.countRecentEmailVerification(FRESH_EMAIL, "register", 3600)).thenReturn(5L);

        ApiException taken = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL)), ApiException.class);
        ApiException fresh = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL)), ApiException.class);

        assertThat(taken.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(taken.getMessage()).isEqualTo(fresh.getMessage());
    }

    @Test
    void mailFailureIsIndistinguishableAndNeverLeavesRecordBehind() {
        when(repository.findUserByEmail(TAKEN_EMAIL)).thenReturn(Optional.of(user(TAKEN_EMAIL)));
        ApiException failure = new ApiException(HttpStatus.BAD_GATEWAY, "注册邮件发送失败，请检查 SMTP 服务器配置。");
        doThrow(failure).when(smtpMailService).sendVerificationCode(anyString(), anyString(), anyInt());
        doThrow(failure).when(smtpMailService).sendEmailAlreadyRegisteredNotice(anyString());

        ApiException taken = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL)), ApiException.class);
        ApiException fresh = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL)), ApiException.class);

        assertThat(taken.status()).isEqualTo(HttpStatus.BAD_GATEWAY);
        assertThat(taken.getMessage()).isEqualTo(fresh.getMessage());
        // 发信失败不落记录（与修复前一致）：失败面同样不可用于区分邮箱是否已注册。
        verify(repository, never()).createEmailVerificationCode(
                anyString(), anyString(), anyString(), anyString(), any(OffsetDateTime.class));
    }

    private static UserRecord user(String email) {
        return new UserRecord(UUID.randomUUID(), email, null, null, null, null,
                null, null, null, null, email, null, "ACTIVE");
    }
}
