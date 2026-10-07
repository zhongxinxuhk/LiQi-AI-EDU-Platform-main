package cn.sec.hn.lqedu.iam;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.Instant;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * 两步验证的真实数据库集成测试（P1-20）。
 *
 * <p>为什么需要它：登记 → 确认 → 登录校验 → 锁定 → 备用码消费 → 关闭这条链
 * 全部落在手写 SQL（upsert / 行锁 / 部分索引 / 一次性消费）上，把 Repository
 * mock 掉验证不到任何真实语义。这里用免 Docker 的嵌入式 PG 跑 V1..V26
 * 全量迁移后直接对真库断言；所有夹具由用例在测试期写入，迁移不带种子数据。
 */
class TwoFactorDbIT {

    private static final UUID USER_ID = UUID.fromString("11111111-1111-1111-1111-111111111111");
    private static final String USERNAME = "stu-it-01";

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static TwoFactorService service;

    private static int twoFactorRowsAtMigration;
    private static int backupCodeRowsAtMigration;

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
        postgres = EmbeddedPostgres.builder()
                .setPort(0)
                .setLocaleConfig("locale", "C")
                .start();

        DataSource dataSource = postgres.getPostgresDatabase();
        jdbc = new JdbcTemplate(dataSource);

        Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .load()
                .migrate();

        // 采样必须在写入任何夹具之前：V26 不允许自带本域的种子数据
        twoFactorRowsAtMigration = countTwoFactorRows();
        backupCodeRowsAtMigration = countBackupCodeRows();

        service = new TwoFactorService(new TwoFactorRepository(jdbc), new IamRepository(jdbc));
    }

    @BeforeEach
    void cleanTablesAndSeedUser() {
        jdbc.update("DELETE FROM sys_user_two_factor_backup_code");
        jdbc.update("DELETE FROM sys_user_two_factor");
        jdbc.update("DELETE FROM app_user WHERE id = ?", USER_ID);
        jdbc.update("INSERT INTO app_user (id, username, status) VALUES (?, ?, 'ACTIVE')", USER_ID, USERNAME);
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    /* ══════════════════════ 迁移与种子口径 ══════════════════════ */

    @Test
    void migrationsCarryNoTwoFactorState() {
        assertThat(twoFactorRowsAtMigration).isZero();
        assertThat(backupCodeRowsAtMigration).isZero();
    }

    /* ══════════════════════ 登记 → 启用 → 登录 ══════════════════════ */

    @Test
    void enrollPendingDoesNotGateLoginUntilConfirmed() {
        TwoFactorEnrollResponse enrollment = service.enroll(USER_ID);

        TwoFactorStatusResponse pending = service.status(USER_ID);
        assertThat(pending.pending()).isTrue();
        assertThat(pending.enabled()).isFalse();

        // 仅登记（PENDING）不拦截登录
        service.enforceLogin(USER_ID, null);
        assertThat(service.status(USER_ID).enabled()).isFalse();

        TwoFactorConfirmResponse confirmed = service.confirm(USER_ID,
                TotpGenerator.generate(enrollment.secret(), Instant.now()));

        assertThat(confirmed.backupCodes()).hasSize(10);
        TwoFactorStatusResponse enabled = service.status(USER_ID);
        assertThat(enabled.enabled()).isTrue();
        assertThat(enabled.pending()).isFalse();
        assertThat(enabled.enabledAt()).isNotNull();
        assertThat(enabled.backupCodesRemaining()).isEqualTo(10);

        // 启用后：缺码即被拦截
        ApiException required = catchThrowableOfType(() -> service.enforceLogin(USER_ID, null), ApiException.class);
        assertThat(required.code()).isEqualTo("TWO_FACTOR_REQUIRED");

        // 正确验证码放行，且失败计数清零
        service.enforceLogin(USER_ID, TotpGenerator.generate(enrollment.secret(), Instant.now()));
        assertThat(failedAttempts()).isZero();

        // 库里只存 BCrypt 哈希，明文备用码不可检索
        List<String> stored = jdbc.queryForList(
                "SELECT code_hash FROM sys_user_two_factor_backup_code", String.class);
        assertThat(stored).hasSize(10);
        assertThat(stored).allSatisfy(hash -> assertThat(hash).startsWith("$2"));
        assertThat(stored).doesNotContainAnyElementsOf(confirmed.backupCodes());
    }

    @Test
    void reEnrollReplacesPendingSecret() {
        String firstSecret = service.enroll(USER_ID).secret();
        String secondSecret = service.enroll(USER_ID).secret();

        assertThat(secondSecret).isNotEqualTo(firstSecret);
        // 旧密钥作废：用旧 key 生成的验证码无法确认
        ApiException rejected = catchThrowableOfType(
                () -> service.confirm(USER_ID, TotpGenerator.generate(firstSecret, Instant.now())),
                ApiException.class);
        assertThat(rejected.status().value()).isEqualTo(400);

        service.confirm(USER_ID, TotpGenerator.generate(secondSecret, Instant.now()));
        assertThat(service.status(USER_ID).enabled()).isTrue();
    }

    /* ══════════════════════ 失败计数与锁定 ══════════════════════ */

    @Test
    void fiveFailuresLockTheAccountAndLockBlocksEvenValidCodes() {
        String secret = enableWithBackupCodes().secret();

        for (int attempt = 1; attempt <= 4; attempt++) {
            ApiException invalid = catchThrowableOfType(
                    () -> service.enforceLogin(USER_ID, "abc123"), ApiException.class);
            assertThat(invalid.code()).isEqualTo("TWO_FACTOR_INVALID");
        }
        assertThat(failedAttempts()).isEqualTo(4);

        ApiException locked = catchThrowableOfType(
                () -> service.enforceLogin(USER_ID, "abc123"), ApiException.class);
        assertThat(locked.code()).isEqualTo("TWO_FACTOR_LOCKED");
        assertThat(lockedUntil()).isNotNull();

        // 锁定期内即使验证码正确也拒绝（防止「爆破到正确为止」）
        ApiException stillLocked = catchThrowableOfType(
                () -> service.enforceLogin(USER_ID, TotpGenerator.generate(secret, Instant.now())),
                ApiException.class);
        assertThat(stillLocked.code()).isEqualTo("TWO_FACTOR_LOCKED");

        // 锁定到期后回到完整预算：第一次失败计数从 1 重新开始
        jdbc.update("UPDATE sys_user_two_factor SET locked_until = NOW() - INTERVAL '1 second' WHERE user_id = ?", USER_ID);
        ApiException afterExpiry = catchThrowableOfType(
                () -> service.enforceLogin(USER_ID, "abc123"), ApiException.class);
        assertThat(afterExpiry.code()).isEqualTo("TWO_FACTOR_INVALID");
        assertThat(failedAttempts()).isEqualTo(1);
        assertThat(lockedUntil()).isNull();

        // 正确验证码立即恢复放行并清空计数
        service.enforceLogin(USER_ID, TotpGenerator.generate(secret, Instant.now()));
        assertThat(failedAttempts()).isZero();
    }

    /* ══════════════════════ 备用码 ══════════════════════ */

    @Test
    void backupCodeIsSingleUseAndCountsDown() {
        EnabledFixture fixture = enableWithBackupCodes();

        service.enforceLogin(USER_ID, fixture.backupCodes().get(0));
        assertThat(service.status(USER_ID).backupCodesRemaining()).isEqualTo(9);

        // 同一备用码不可复用：第二次被拒并按失败计数处理
        ApiException reused = catchThrowableOfType(
                () -> service.enforceLogin(USER_ID, fixture.backupCodes().get(0)), ApiException.class);
        assertThat(reused.code()).isEqualTo("TWO_FACTOR_INVALID");

        // 另一个备用码仍然有效，并清空上一次失败计数
        service.enforceLogin(USER_ID, fixture.backupCodes().get(1));
        assertThat(service.status(USER_ID).backupCodesRemaining()).isEqualTo(8);
        assertThat(failedAttempts()).isZero();

        Integer usedCount = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_user_two_factor_backup_code WHERE used_at IS NOT NULL", Integer.class);
        assertThat(usedCount).isEqualTo(2);
    }

    /* ══════════════════════ 关闭 ══════════════════════ */

    @Test
    void disableConsumesCredentialAndRemovesAllState() {
        EnabledFixture fixture = enableWithBackupCodes();

        service.disable(USER_ID, fixture.backupCodes().get(0));

        assertThat(countTwoFactorRows()).isZero();
        assertThat(countBackupCodeRows()).isZero();
        TwoFactorStatusResponse status = service.status(USER_ID);
        assertThat(status.enabled()).isFalse();

        // 关闭后登录不再要求验证码
        service.enforceLogin(USER_ID, null);
    }

    @Test
    void disableWithoutEnrollmentConflicts() {
        ApiException thrown = catchThrowableOfType(() -> service.disable(USER_ID, "123456"), ApiException.class);
        assertThat(thrown.status().value()).isEqualTo(409);
    }

    @Test
    void deletingUserCascadesTwoFactorState() {
        enableWithBackupCodes();

        jdbc.update("DELETE FROM app_user WHERE id = ?", USER_ID);

        assertThat(countTwoFactorRows()).isZero();
        assertThat(countBackupCodeRows()).isZero();
    }

    /* ══════════════════════ 辅助 ══════════════════════ */

    private record EnabledFixture(String secret, List<String> backupCodes) {
    }

    private static EnabledFixture enableWithBackupCodes() {
        TwoFactorEnrollResponse enrollment = service.enroll(USER_ID);
        TwoFactorConfirmResponse confirmed = service.confirm(USER_ID,
                TotpGenerator.generate(enrollment.secret(), Instant.now()));
        return new EnabledFixture(enrollment.secret(), confirmed.backupCodes());
    }

    private static int failedAttempts() {
        return Optional.ofNullable(jdbc.queryForObject(
                "SELECT failed_attempts FROM sys_user_two_factor WHERE user_id = ?", Integer.class, USER_ID)).orElse(-1);
    }

    private static OffsetDateTime lockedUntil() {
        return jdbc.queryForObject(
                "SELECT locked_until FROM sys_user_two_factor WHERE user_id = ?", OffsetDateTime.class, USER_ID);
    }

    private static int countTwoFactorRows() {
        return Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_two_factor", Integer.class)).orElse(-1);
    }

    private static int countBackupCodeRows() {
        return Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_two_factor_backup_code", Integer.class)).orElse(-1);
    }
}