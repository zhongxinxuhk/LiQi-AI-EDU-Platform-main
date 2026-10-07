package cn.sec.hn.lqedu.auth;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.util.Optional;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 登录会话状态的真实数据库集成测试（P1-12）。
 *
 * <p>为什么需要它：挑战的「一次性消费」（{@code DELETE ... RETURNING}）与单设备占用的
 * upsert / 过期语义都是手写 SQL —— 单元测试把 Repository 全 mock 掉，验证不到
 * 「并发 / 过期边界下到底删没删、写没写」。这里用免 Docker 的嵌入式 PG 16.9
 * 真实跑 {@code V1..V24} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由用例在测试期写入，不进任何迁移脚本。
 */
class AuthSessionStateDbIT {

    private static final String CHALLENGE_ID = "0123456789abcdef0123456789abcdef";
    private static final String NONCE = "fedcba9876543210fedcba9876543210";
    private static final String DEVICE_A = "aaaaaaaaaaaaaaaaaaaaaaaaaaaaaaaa";
    private static final String DEVICE_B = "bbbbbbbbbbbbbbbbbbbbbbbbbbbbbbbb";

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static AuthSessionStateService service;

    private static int challengeRowsAtMigration;
    private static int activeLoginRowsAtMigration;

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
        // locale 必须钉成 C：与容器生产一致，避免中文 ORDER BY 随宿主机排序规则漂移。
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

        // 必须在写入任何夹具之前采样：迁移不得自带本域的种子数据
        challengeRowsAtMigration = countChallenges();
        activeLoginRowsAtMigration = countActiveLogins();

        service = new AuthSessionStateService(new AuthChallengeRepository(jdbc), new ActiveLoginRepository(jdbc));
    }

    @BeforeEach
    void cleanTables() {
        jdbc.update("DELETE FROM sys_auth_challenge");
        jdbc.update("DELETE FROM sys_auth_active_login");
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    /* ══════════════════════════ 迁移与种子口径 ══════════════════════════ */

    @Test
    void migrationsCarryNoAuthState() {
        assertThat(challengeRowsAtMigration).isZero();
        assertThat(activeLoginRowsAtMigration).isZero();
    }

    /* ══════════════════════════ 挑战 ══════════════════════════ */

    @Test
    void challengeIsSingleUse() {
        service.createChallenge(CHALLENGE_ID, NONCE, "student", OffsetDateTime.now().plusMinutes(2));

        Optional<AuthSessionStateService.ConsumedChallenge> first = service.consumeChallenge(CHALLENGE_ID);
        Optional<AuthSessionStateService.ConsumedChallenge> second = service.consumeChallenge(CHALLENGE_ID);

        assertThat(first).contains(new AuthSessionStateService.ConsumedChallenge(NONCE, "student"));
        assertThat(second).isEmpty();
        assertThat(countChallenges()).isZero();
    }

    @Test
    void expiredChallengeCannotBeConsumed() {
        jdbc.update("""
                INSERT INTO sys_auth_challenge (challenge_id, nonce, role, expires_at)
                VALUES (?, ?, 'teacher', NOW() - INTERVAL '1 second')
                """, CHALLENGE_ID, NONCE);

        assertThat(service.consumeChallenge(CHALLENGE_ID)).isEmpty();
        // 过期行消费不掉，但也必须仍留在原处 —— 由 purge 统一清除，而不是被「顺带删掉」
        assertThat(countChallenges()).isEqualTo(1);

        service.createChallenge("ffffffffffffffffffffffffffffffff", NONCE, "admin", OffsetDateTime.now().plusMinutes(1));

        assertThat(countChallenges()).isEqualTo(1);
    }

    /* ══════════════════════════ 单设备守卫 ══════════════════════════ */

    @Test
    void firstLoginWritesRowWithSevenDayExpiry() {
        OffsetDateTime before = OffsetDateTime.now();

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("Stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isTrue();
        var row = jdbc.queryForMap("SELECT * FROM sys_auth_active_login");
        assertThat(row.get("role")).isEqualTo("student");
        assertThat(row.get("username")).isEqualTo("stu-01");
        assertThat(row.get("device_id")).isEqualTo(DEVICE_A);
        assertThat(row.get("device_label")).isEqualTo("Chrome / Win32");
        OffsetDateTime expiresAt = jdbc.queryForObject(
                "SELECT expires_at FROM sys_auth_active_login", OffsetDateTime.class);
        assertThat(expiresAt).isAfter(before.plusDays(7).minusMinutes(1));
        assertThat(expiresAt).isBefore(before.plusDays(7).plusMinutes(1));
    }

    @Test
    void sameDeviceRefreshesInsteadOfInsertingSecondRow() {
        service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);
        OffsetDateTime firstSeen = jdbc.queryForObject(
                "SELECT last_seen_at FROM sys_auth_active_login", OffsetDateTime.class);

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isTrue();
        assertThat(countActiveLogins()).isEqualTo(1);
        OffsetDateTime lastSeen = jdbc.queryForObject(
                "SELECT last_seen_at FROM sys_auth_active_login", OffsetDateTime.class);
        assertThat(lastSeen).isAfterOrEqualTo(firstSeen);
    }

    @Test
    void otherDeviceConflictsWithOccupantAndLeavesRowUntouched() {
        service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);
        OffsetDateTime lastSeenBefore = jdbc.queryForObject(
                "SELECT last_seen_at FROM sys_auth_active_login", OffsetDateTime.class);

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "student", DEVICE_B, "Edge / Win10", false);

        assertThat(outcome.allowed()).isFalse();
        assertThat(outcome.deviceLabel()).isEqualTo("Chrome / Win32");
        assertThat(outcome.lastSeenAt().toInstant()).isEqualTo(lastSeenBefore.toInstant());
        assertThat(jdbc.queryForObject("SELECT device_id FROM sys_auth_active_login", String.class))
                .isEqualTo(DEVICE_A);
    }

    @Test
    void replaceTakesOverFromOtherDevice() {
        service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "student", DEVICE_B, "Edge / Win10", true);

        assertThat(outcome.allowed()).isTrue();
        assertThat(countActiveLogins()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT device_id FROM sys_auth_active_login", String.class))
                .isEqualTo(DEVICE_B);
        assertThat(jdbc.queryForObject("SELECT device_label FROM sys_auth_active_login", String.class))
                .isEqualTo("Edge / Win10");
    }

    @Test
    void expiredOccupancyIsIgnoredAndOverwritten() {
        jdbc.update("""
                INSERT INTO sys_auth_active_login
                    (role, username, device_id, device_label, last_seen_at, expires_at)
                VALUES ('student', 'stu-01', ?, 'Edge / Win10', NOW() - INTERVAL '8 days', NOW() - INTERVAL '1 day')
                """, DEVICE_B);

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isTrue();
        assertThat(jdbc.queryForObject("SELECT device_id FROM sys_auth_active_login", String.class))
                .isEqualTo(DEVICE_A);
    }

    @Test
    void usernameIsCaseAndWhitespaceInsensitive() {
        service.guardSingleDevice("Stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("  sTu-01 ", "student", DEVICE_A, "Chrome / Win32", false);

        assertThat(outcome.allowed()).isTrue();
        assertThat(countActiveLogins()).isEqualTo(1);
    }

    @Test
    void roleSwitchDoesNotBypassSingleDevice() {
        // 复盘修正回归：role 是信封自选值，不该成为第二条占用的通行证（V25 主键收紧为 username）。
        service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        AuthSessionStateService.SessionGuardOutcome outcome =
                service.guardSingleDevice("stu-01", "teacher", DEVICE_B, "Edge / Win10", false);

        assertThat(outcome.allowed()).isFalse();
        assertThat(outcome.deviceLabel()).isEqualTo("Chrome / Win32");
        assertThat(countActiveLogins()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT device_id FROM sys_auth_active_login", String.class))
                .isEqualTo(DEVICE_A);

        // 替换后 role 列刷新为最近一次登录声明的角色（记录列，不参与键）。
        assertThat(service.guardSingleDevice("stu-01", "teacher", DEVICE_B, "Edge / Win10", true).allowed()).isTrue();
        assertThat(jdbc.queryForObject("SELECT role FROM sys_auth_active_login", String.class))
                .isEqualTo("teacher");
    }

    @Test
    void usernameIsTheOnlyOccupancyKeyAtDatabaseLevel() {
        service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_auth_active_login
                    (username, role, device_id, device_label, last_seen_at, expires_at)
                VALUES ('stu-01', 'teacher', ?, 'Edge / Win10', NOW(), NOW() + INTERVAL '7 days')
                """, DEVICE_B)).isInstanceOf(DataIntegrityViolationException.class);
    }

    @Test
    void purgeRemovesOnlyExpiredRows() {
        service.guardSingleDevice("stu-01", "student", DEVICE_A, "Chrome / Win32", false);
        jdbc.update("""
                INSERT INTO sys_auth_active_login
                    (role, username, device_id, device_label, last_seen_at, expires_at)
                VALUES ('teacher', 'tea-01', ?, 'Edge / Win10', NOW() - INTERVAL '8 days', NOW() - INTERVAL '1 second')
                """, DEVICE_B);

        int purged = service.purgeForMaintenance();

        assertThat(purged).isEqualTo(1);
        assertThat(countActiveLogins()).isEqualTo(1);
        assertThat(jdbc.queryForObject("SELECT username FROM sys_auth_active_login", String.class))
                .isEqualTo("stu-01");
    }

    private static int countChallenges() {
        return Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM sys_auth_challenge", Integer.class)).orElse(-1);
    }

    private static int countActiveLogins() {
        return Optional.ofNullable(jdbc.queryForObject("SELECT COUNT(*) FROM sys_auth_active_login", Integer.class)).orElse(-1);
    }
}