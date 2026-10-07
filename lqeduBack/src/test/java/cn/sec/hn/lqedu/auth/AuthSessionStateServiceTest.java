package cn.sec.hn.lqedu.auth;

import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.InOrder;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.inOrder;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 登录会话状态服务的单元测试（P1-12）。
 *
 * <p>SQL 语义由 {@link AuthSessionStateDbIT} 用真实 PG 覆盖；这里测的是服务层
 * 的校验口径与「放行 / 冲突 / 替换」决策分支（把 Repository 全 mock 掉）。
 */
@ExtendWith(MockitoExtension.class)
class AuthSessionStateServiceTest {

    private static final String CHALLENGE_ID = "0123456789abcdef0123456789abcdef";
    private static final String NONCE = "fedcba9876543210fedcba9876543210";
    private static final String DEVICE_A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String DEVICE_B = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

    @Mock
    private AuthChallengeRepository challengeRepository;

    @Mock
    private ActiveLoginRepository activeLoginRepository;

    @InjectMocks
    private AuthSessionStateService service;

    /* ══════════════════════ 挑战 ══════════════════════ */

    @Test
    void createChallenge_rejectsMissingAndPastExpiry() {
        assertThatThrownBy(() -> service.createChallenge(CHALLENGE_ID, NONCE, "student", null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("缺少挑战有效期");
        assertThatThrownBy(() -> service.createChallenge(CHALLENGE_ID, NONCE, "student", OffsetDateTime.now().minusSeconds(1)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("必须晚于当前时间");
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void createChallenge_rejectsTtlBeyondCap() {
        assertThatThrownBy(() -> service.createChallenge(
                CHALLENGE_ID, NONCE, "student", OffsetDateTime.now().plus(AuthSessionStateService.MAX_CHALLENGE_TTL).plusMinutes(1)))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("超出上限");
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void createChallenge_rejectsBlankIdAndUnknownRole() {
        OffsetDateTime valid = OffsetDateTime.now().plusMinutes(2);
        assertThatThrownBy(() -> service.createChallenge("   ", NONCE, "student", valid))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("challengeId");
        assertThatThrownBy(() -> service.createChallenge(CHALLENGE_ID, " ", "student", valid))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("nonce");
        assertThatThrownBy(() -> service.createChallenge(CHALLENGE_ID, NONCE, "mentor", valid))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("角色");
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void createChallenge_purgesExpiredThenInserts() {
        OffsetDateTime expiresAt = OffsetDateTime.now().plusMinutes(2);

        service.createChallenge(CHALLENGE_ID, NONCE, "teacher", expiresAt);

        InOrder order = inOrder(challengeRepository);
        order.verify(challengeRepository).purgeExpired();
        order.verify(challengeRepository).insert(eq(CHALLENGE_ID), eq(NONCE), eq("teacher"), any(OffsetDateTime.class));
    }

    @Test
    void consumeChallenge_blankOversizedIdReturnsEmptyWithoutHittingStore() {
        assertThat(service.consumeChallenge(null)).isEmpty();
        assertThat(service.consumeChallenge("   ")).isEmpty();
        assertThat(service.consumeChallenge("x".repeat(65))).isEmpty();
        verifyNoInteractions(challengeRepository);
    }

    @Test
    void consumeChallenge_trimsIdAndMapsRow() {
        when(challengeRepository.consume(CHALLENGE_ID))
                .thenReturn(Optional.of(new AuthChallengeRepository.ChallengeRow(NONCE, "admin")));

        Optional<AuthSessionStateService.ConsumedChallenge> consumed =
                service.consumeChallenge("  " + CHALLENGE_ID + "  ");

        assertThat(consumed).contains(new AuthSessionStateService.ConsumedChallenge(NONCE, "admin"));
    }

    /* ══════════════════════ 单设备守卫 ══════════════════════ */

    @Test
    void guard_firstLoginInsertsNormalizedRowAndPermits() {
        when(activeLoginRepository.findForUpdate("stu-01")).thenReturn(Optional.empty());

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("  STU-01  ", "student", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isTrue();
        verify(activeLoginRepository).lockByKey("stu-01");
        verify(activeLoginRepository).insert(
                eq("stu-01"), eq("student"), eq(DEVICE_A), eq("Chrome / Win32"),
                any(OffsetDateTime.class), any(OffsetDateTime.class));
        verify(activeLoginRepository, never()).update(any(), any(), any(), any(), any(), any());
    }

    @Test
    void guard_sameDevicePermitsAndRefreshes() {
        when(activeLoginRepository.findForUpdate("stu-01")).thenReturn(Optional.of(
                row(DEVICE_A, "Chrome / Win32", OffsetDateTime.now().plusDays(6))));

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isTrue();
        verify(activeLoginRepository).update(
                eq("stu-01"), eq("student"), eq(DEVICE_A), eq("Chrome / Win32"),
                any(OffsetDateTime.class), any(OffsetDateTime.class));
        verify(activeLoginRepository, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void guard_otherDeviceConflictsWithOccupantDetailsWithoutWriting() {
        OffsetDateTime lastSeen = OffsetDateTime.now().minusHours(3);
        when(activeLoginRepository.findForUpdate("stu-01")).thenReturn(Optional.of(
                new ActiveLoginRepository.ActiveLoginRow(DEVICE_B, "Edge / Win10", lastSeen, OffsetDateTime.now().plusDays(5))));

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isFalse();
        assertThat(outcome.deviceLabel()).isEqualTo("Edge / Win10");
        assertThat(outcome.lastSeenAt()).isEqualTo(lastSeen);
        verify(activeLoginRepository, never()).update(any(), any(), any(), any(), any(), any());
        verify(activeLoginRepository, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void guard_replaceTakesOverFromOtherDevice() {
        when(activeLoginRepository.findForUpdate("root")).thenReturn(Optional.of(
                row(DEVICE_B, "Edge / Win10", OffsetDateTime.now().minusHours(1))));

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("root", "admin", DEVICE_A, "Chrome / Win32", true);

        assertThat(outcome.allowed()).isTrue();
        verify(activeLoginRepository).update(
                eq("root"), eq("admin"), eq(DEVICE_A), eq("Chrome / Win32"),
                any(OffsetDateTime.class), any(OffsetDateTime.class));
    }

    @Test
    void guard_treatsExpiredRowAsAbsent() {
        when(activeLoginRepository.findForUpdate("tea-01")).thenReturn(Optional.of(
                row(DEVICE_B, "Edge / Win10", OffsetDateTime.now().minusDays(1))));

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("tea-01", "teacher", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isTrue();
        verify(activeLoginRepository).update(
                eq("tea-01"), eq("teacher"), eq(DEVICE_A), eq("Chrome / Win32"),
                any(OffsetDateTime.class), any(OffsetDateTime.class));
    }

    @Test
    void guard_roleSwitchDoesNotBypassSingleDevice() {
        // 复盘修正回归：同一账号换一个「信封 role」（客户端自选）再登录，仍按同一占用判定，
        // 不能凭 role 不同在另一台设备拿到第二条并行会话。
        when(activeLoginRepository.findForUpdate("stu-01")).thenReturn(Optional.of(
                row(DEVICE_B, "Edge / Win10", OffsetDateTime.now().plusDays(5))));

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "teacher", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isFalse();
        assertThat(outcome.deviceLabel()).isEqualTo("Edge / Win10");
        verify(activeLoginRepository, never()).insert(any(), any(), any(), any(), any(), any());
    }

    @Test
    void guard_rejectsMissingUsernameMissingDeviceAndUnknownRole() {
        assertThatThrownBy(() -> service.guardSingleDevice("   ", "student", DEVICE_A, "Chrome / Win32", false))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("用户名");
        assertThatThrownBy(() -> service.guardSingleDevice("stu-01", "student", "  ", "Chrome / Win32", false))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("deviceId");
        assertThatThrownBy(() -> service.guardSingleDevice("stu-01", "student", DEVICE_A, "   ", false))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("deviceLabel");
        assertThatThrownBy(() -> service.guardSingleDevice("stu-01", "mentor", DEVICE_A, "Chrome / Win32", false))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("角色");
        verifyNoInteractions(activeLoginRepository);
    }

    private static ActiveLoginRepository.ActiveLoginRow row(String deviceId, String deviceLabel, OffsetDateTime expiresAt) {
        return new ActiveLoginRepository.ActiveLoginRow(deviceId, deviceLabel, OffsetDateTime.now().minusMinutes(5), expiresAt);
    }
}