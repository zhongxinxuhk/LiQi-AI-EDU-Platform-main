package cn.sec.hn.lqedu.iam;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.ArgumentCaptor;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;
import org.springframework.security.crypto.bcrypt.BCryptPasswordEncoder;

import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.anyString;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * 两步验证服务单元测试（P1-20）。
 *
 * <p>SQL 语义由 {@link TwoFactorDbIT} 用真实 PG 覆盖；这里测服务层分支：
 * 状态口径、登记 / 确认 / 关闭的校验、登录期拦截的四种结局（放行 / 缺码 /
 * 错码计数 / 锁定）以及备用码只消费一次。
 */
@ExtendWith(MockitoExtension.class)
class TwoFactorServiceTest {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    /** RFC 6238 测试密钥（ASCII "12345678901234567890"）。 */
    private static final String SECRET = "GEZDGNBVGY3TQOJQGEZDGNBVGY3TQOJQ";
    private static final String USERNAME = "stu-01";

    @Mock
    private TwoFactorRepository repository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private TwoFactorService service;

    /* ══════════════════════ 状态 ══════════════════════ */

    @Test
    void status_notEnrolledReportsDisabledWithoutCountingCodes() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.find(USER_ID)).thenReturn(Optional.empty());

        TwoFactorStatusResponse response = service.status(USER_ID);

        assertThat(response.enabled()).isFalse();
        assertThat(response.pending()).isFalse();
        assertThat(response.enabledAt()).isNull();
        assertThat(response.backupCodesRemaining()).isZero();
        verify(repository, never()).countUnusedBackupCodes(any());
    }

    @Test
    void status_enabledReportsEnabledAtAndRemainingCodes() {
        OffsetDateTime enabledAt = OffsetDateTime.now().minusDays(1);
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.find(USER_ID)).thenReturn(Optional.of(
                new TwoFactorRepository.TwoFactorRow(SECRET, "ENABLED", 0, null, enabledAt)));
        when(repository.countUnusedBackupCodes(USER_ID)).thenReturn(7);

        TwoFactorStatusResponse response = service.status(USER_ID);

        assertThat(response.enabled()).isTrue();
        assertThat(response.pending()).isFalse();
        assertThat(response.enabledAt()).isEqualTo(enabledAt);
        assertThat(response.backupCodesRemaining()).isEqualTo(7);
    }

    @Test
    void status_missingUserReturns404() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.empty());

        ApiException thrown = catchThrowableOfType(() -> service.status(USER_ID), ApiException.class);

        assertThat(thrown.status()).isEqualTo(HttpStatus.NOT_FOUND);
    }

    /* ══════════════════════ 登记 / 确认 ══════════════════════ */

    @Test
    void enroll_generatesBase32SecretAndOtpauthUri() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.empty());

        TwoFactorEnrollResponse response = service.enroll(USER_ID);

        assertThat(response.secret()).matches("[A-Z2-7]{32}");
        assertThat(Base32Codec.decode(response.secret())).hasSize(TwoFactorService.SECRET_BYTES);
        assertThat(response.otpauthUri())
                .startsWith("otpauth://totp/LiQi-AI-EDU%3Astu-01?secret=" + response.secret())
                .contains("&issuer=LiQi-AI-EDU")
                .contains("&algorithm=SHA1&digits=6&period=30");
        assertThat(response.accountName()).isEqualTo(USERNAME);
        assertThat(response.digits()).isEqualTo(6);

        ArgumentCaptor<String> secretCaptor = ArgumentCaptor.forClass(String.class);
        verify(repository).upsertPending(eq(USER_ID), secretCaptor.capture());
        assertThat(secretCaptor.getValue()).isEqualTo(response.secret());
        verify(repository).deleteBackupCodes(USER_ID);
    }

    @Test
    void enroll_rejectedWhenAlreadyEnabled() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 0, null)));

        ApiException thrown = catchThrowableOfType(() -> service.enroll(USER_ID), ApiException.class);

        assertThat(thrown.status()).isEqualTo(HttpStatus.CONFLICT);
        verify(repository, never()).upsertPending(any(), anyString());
    }

    @Test
    void confirm_requiresPendingEnrollment() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.empty());

        ApiException thrown = catchThrowableOfType(() -> service.confirm(USER_ID, "123456"), ApiException.class);

        assertThat(thrown.status()).isEqualTo(HttpStatus.CONFLICT);
        verify(repository, never()).replaceBackupCodes(any(), any());
    }

    @Test
    void confirm_rejectsMalformedCodeWithoutTouchingBackupCodes() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("PENDING", 0, null)));

        ApiException thrown = catchThrowableOfType(() -> service.confirm(USER_ID, "abc123"), ApiException.class);

        assertThat(thrown.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).replaceBackupCodes(any(), any());
        verify(repository, never()).enable(any(), any());
    }

    @Test
    @SuppressWarnings("unchecked")
    void confirm_enablesAndReturnsTenHashedOneTimeBackupCodes() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("PENDING", 0, null)));
        String code = TotpGenerator.generate(SECRET, Instant.now());

        TwoFactorConfirmResponse response = service.confirm(USER_ID, code);

        assertThat(response.backupCodes()).hasSize(TwoFactorService.BACKUP_CODE_COUNT);
        assertThat(response.enabledAt()).isNotNull();
        assertThat(response.backupCodes()).allSatisfy(plain ->
                assertThat(plain).matches("[A-HJ-NP-Z2-9]{" + TwoFactorService.BACKUP_CODE_LENGTH + "}"));

        ArgumentCaptor<List<String>> hashes = ArgumentCaptor.forClass(List.class);
        verify(repository).replaceBackupCodes(eq(USER_ID), hashes.capture());
        assertThat(hashes.getValue()).hasSize(TwoFactorService.BACKUP_CODE_COUNT);
        BCryptPasswordEncoder verifier = new BCryptPasswordEncoder();
        for (int index = 0; index < hashes.getValue().size(); index++) {
            assertThat(hashes.getValue().get(index)).startsWith("$2");
            // 明文与哈希一一对应：库中不存在可复原的明文
            assertThat(verifier.matches(response.backupCodes().get(index), hashes.getValue().get(index))).isTrue();
        }
        verify(repository).enable(eq(USER_ID), any(OffsetDateTime.class));
    }

    /* ══════════════════════ 登录期校验 ══════════════════════ */

    @Test
    void enforceLogin_passesWhenNotEnrolledOrStillPending() {
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.empty());
        service.enforceLogin(USER_ID, null);

        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("PENDING", 0, null)));
        service.enforceLogin(USER_ID, "whatever");

        verify(repository, never()).clearFailures(any());
        verify(repository, never()).updateFailure(any(), anyInt(), any(), any());
    }

    @Test
    void enforceLogin_requiresCodeWhenEnabled() {
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 0, null)));

        ApiException thrown = catchThrowableOfType(() -> service.enforceLogin(USER_ID, "   "), ApiException.class);

        assertThat(thrown.status()).isEqualTo(HttpStatus.UNAUTHORIZED);
        assertThat(thrown.code()).isEqualTo("TWO_FACTOR_REQUIRED");
    }

    @Test
    void enforceLogin_rejectsEvenValidCodeWhileLocked() {
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(
                row("ENABLED", 3, OffsetDateTime.now().plusMinutes(5))));
        String valid = TotpGenerator.generate(SECRET, Instant.now());

        ApiException thrown = catchThrowableOfType(() -> service.enforceLogin(USER_ID, valid), ApiException.class);

        assertThat(thrown.code()).isEqualTo("TWO_FACTOR_LOCKED");
        verify(repository, never()).clearFailures(any());
        verify(repository, never()).updateFailure(any(), anyInt(), any(), any());
    }

    @Test
    void enforceLogin_acceptsTotpAndClearsFailures() {
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 2, null)));
        String valid = TotpGenerator.generate(SECRET, Instant.now());

        service.enforceLogin(USER_ID, valid);

        verify(repository).clearFailures(USER_ID);
        verify(repository, never()).updateFailure(any(), anyInt(), any(), any());
    }

    @Test
    void enforceLogin_acceptsUnusedBackupCodeAndConsumesIt() {
        String backupCode = "ABCDEFGHJK";
        String hash = new BCryptPasswordEncoder().encode(backupCode);
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 0, null)));
        when(repository.findUnusedBackupCodeHashes(USER_ID)).thenReturn(List.of(hash));
        when(repository.markBackupCodeUsed(eq(USER_ID), eq(hash), any(OffsetDateTime.class))).thenReturn(1);

        service.enforceLogin(USER_ID, "abcde-fghjk");

        verify(repository).markBackupCodeUsed(eq(USER_ID), eq(hash), any(OffsetDateTime.class));
        verify(repository).clearFailures(USER_ID);
    }

    @Test
    void enforceLogin_countsInvalidCodeAsFirstFailure() {
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 0, null)));

        ApiException thrown = catchThrowableOfType(() -> service.enforceLogin(USER_ID, "abc123"), ApiException.class);

        assertThat(thrown.code()).isEqualTo("TWO_FACTOR_INVALID");
        verify(repository).updateFailure(eq(USER_ID), eq(1), isNull(), any(OffsetDateTime.class));
    }

    @Test
    void enforceLogin_locksAccountOnFifthFailure() {
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 4, null)));

        ApiException thrown = catchThrowableOfType(() -> service.enforceLogin(USER_ID, "abc123"), ApiException.class);

        assertThat(thrown.code()).isEqualTo("TWO_FACTOR_LOCKED");
        ArgumentCaptor<OffsetDateTime> lockedUntil = ArgumentCaptor.forClass(OffsetDateTime.class);
        verify(repository).updateFailure(eq(USER_ID), eq(5), lockedUntil.capture(), any(OffsetDateTime.class));
        assertThat(lockedUntil.getValue()).isAfter(OffsetDateTime.now().plusMinutes(9));
    }

    @Test
    void enforceLogin_expiredLockGetsFreshRetryBudget() {
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(
                row("ENABLED", 5, OffsetDateTime.now().minusMinutes(1))));

        ApiException thrown = catchThrowableOfType(() -> service.enforceLogin(USER_ID, "abc123"), ApiException.class);

        assertThat(thrown.code()).isEqualTo("TWO_FACTOR_INVALID");
        verify(repository).updateFailure(eq(USER_ID), eq(1), isNull(), any(OffsetDateTime.class));
    }

    /* ══════════════════════ 关闭 ══════════════════════ */

    @Test
    void disable_requiresEnabledState() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("PENDING", 0, null)));

        ApiException thrown = catchThrowableOfType(
                () -> service.disable(USER_ID, TotpGenerator.generate(SECRET, Instant.now())), ApiException.class);

        assertThat(thrown.status()).isEqualTo(HttpStatus.CONFLICT);
        verify(repository, never()).deleteAll(any());
    }

    @Test
    void disable_withValidTotpDeletesAllState() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 0, null)));

        service.disable(USER_ID, TotpGenerator.generate(SECRET, Instant.now()));

        verify(repository).deleteAll(USER_ID);
        verify(repository, never()).updateFailure(any(), anyInt(), any(), any());
    }

    @Test
    void disable_countsInvalidCodeAsFailureInsteadOfDeleting() {
        when(iamRepository.findUserById(USER_ID)).thenReturn(Optional.of(user()));
        when(repository.findForUpdate(USER_ID)).thenReturn(Optional.of(row("ENABLED", 0, null)));

        ApiException thrown = catchThrowableOfType(() -> service.disable(USER_ID, "abc123"), ApiException.class);

        assertThat(thrown.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        verify(repository, never()).deleteAll(any());
        verify(repository).updateFailure(eq(USER_ID), eq(1), isNull(), any(OffsetDateTime.class));
    }

    /* ══════════════════════ 备用码规范形式 ══════════════════════ */

    @Test
    void backupCodeCanonicalizationStripsGroupingAndRejectsAmbiguousInput() {
        assertThat(TwoFactorService.canonicalBackupCode("abcde-fghjk")).isEqualTo("ABCDEFGHJK");
        assertThat(TwoFactorService.canonicalBackupCode("ABCD EFGH JK")).isEqualTo("ABCDEFGHJK");
        assertThat(TwoFactorService.canonicalBackupCode("ABCDEFGHJ")).isNull();
        // I / O / 0 / 1 不在字符表内：拒绝歧义录入，而不是猜测用户想输入什么
        assertThat(TwoFactorService.canonicalBackupCode("ABCDEFGHI0")).isNull();
        assertThat(TwoFactorService.canonicalBackupCode(null)).isNull();
    }

    private static UserRecord user() {
        return new UserRecord(USER_ID, USERNAME, null, null, null, null, null, null, null, null, null, null, "ACTIVE");
    }

    private static TwoFactorRepository.TwoFactorRow row(String status, int failedAttempts, OffsetDateTime lockedUntil) {
        return new TwoFactorRepository.TwoFactorRow(
                SECRET,
                status,
                failedAttempts,
                lockedUntil,
                "ENABLED".equals(status) ? OffsetDateTime.now().minusDays(1) : null);
    }
}