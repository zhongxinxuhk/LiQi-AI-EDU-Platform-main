package cn.sec.hn.lqedu.iam;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * 注册发码防用户枚举的真实数据库集成测试（P1-3）。
 *
 * <p>为什么需要它：恒定行为依赖三处真实 SQL 语义 —— 已注册邮箱也照常落记录
 * （否则「连发两次」的 429 即可枚举）、冷却 / 小时窗口按 sent_at 计算、
 * 验证码记录一次性消费。把 Repository mock 掉验证不到这些；这里用免 Docker 的
 * 嵌入式 PG 跑全量迁移后直接断言，SMTP 用录制桩替换（不出网），其余全为真实实现。
 */
class EmailVerificationDbIT {

    private static final String TAKEN_EMAIL = "taken-it@example.com";
    private static final String FRESH_EMAIL = "fresh-it@example.com";

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static IamRepository repository;
    private static RecordingSmtpMailService smtp;
    private static EmailVerificationService service;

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
        repository = new IamRepository(jdbc);
        smtp = new RecordingSmtpMailService();
        service = new EmailVerificationService(repository, smtp);
    }

    @BeforeEach
    void cleanTables() {
        jdbc.update("DELETE FROM iam_email_verification_code");
        jdbc.update("DELETE FROM app_user");
        smtp.codes.clear();
        smtp.notices.clear();
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    @Test
    void freshEmailReceivesUsableCodeThatIsConsumedExactlyOnce() {
        service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL));

        assertThat(smtp.codes).hasSize(1);
        RecordingSmtpMailService.SentCode sent = smtp.codes.get(0);
        assertThat(sent.email()).isEqualTo(FRESH_EMAIL);

        service.verifyRegistrationCode(FRESH_EMAIL, sent.code());
        assertThat(consumedAt(FRESH_EMAIL)).isNotNull();

        ApiException secondAttempt = catchThrowableOfType(
                () -> service.verifyRegistrationCode(FRESH_EMAIL, sent.code()), ApiException.class);
        assertThat(secondAttempt.getMessage()).isEqualTo("邮箱验证码无效或已过期。");
    }

    @Test
    void registeredEmailGetsNoticeAndStillStoresRecordForIndistinguishableRateLimit() {
        seedUser(TAKEN_EMAIL);

        EmailVerificationCodeResponse taken = service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL));
        EmailVerificationCodeResponse fresh = service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL));

        assertThat(smtp.notices).containsExactly(TAKEN_EMAIL);
        assertThat(smtp.codes).hasSize(1);
        assertThat(smtp.codes.get(0).email()).isEqualTo(FRESH_EMAIL);
        assertThat(taken.success()).isTrue();
        assertThat(taken.expiresInSeconds()).isEqualTo(fresh.expiresInSeconds());
        assertThat(taken.cooldownSeconds()).isEqualTo(fresh.cooldownSeconds());
        assertThat(recordCount(TAKEN_EMAIL)).isEqualTo(1L);
        assertThat(recordCount(FRESH_EMAIL)).isEqualTo(1L);
    }

    @Test
    void secondSendWithinCooldownIsRejectedIdenticallyForBoth() {
        seedUser(TAKEN_EMAIL);
        service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL));
        service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL));

        ApiException taken = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL)), ApiException.class);
        ApiException fresh = catchThrowableOfType(
                () -> service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL)), ApiException.class);

        assertThat(taken.status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS);
        assertThat(taken.getMessage()).isEqualTo(fresh.getMessage());
        // 被拒请求不落记录、也不再发信（两条路径一致）。
        assertThat(recordCount(TAKEN_EMAIL)).isEqualTo(1L);
        assertThat(smtp.notices).hasSize(1);
        assertThat(smtp.codes).hasSize(1);
    }

    @Test
    void registeredEmailRecordCannotPassVerificationWithGuesses() {
        seedUser(TAKEN_EMAIL);
        service.sendRegistrationCode(new EmailVerificationCodeRequest(TAKEN_EMAIL));

        ApiException wrong = catchThrowableOfType(
                () -> service.verifyRegistrationCode(TAKEN_EMAIL, "000000"), ApiException.class);

        assertThat(wrong.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(wrong.getMessage()).isEqualTo("邮箱验证码错误。");
        assertThat(attempts(TAKEN_EMAIL)).isEqualTo(1);
        assertThat(consumedAt(TAKEN_EMAIL)).isNull();
    }

    @Test
    void registerNoLongerRevealsEmailExistenceOrUsernameBeforeCodeCheck() {
        seedUser(TAKEN_EMAIL);
        seedUserWithUsername("taken-name", "other@example.com");
        IamService iamService = new IamService(repository, new PasswordHashService(), service,
                new TwoFactorService(new TwoFactorRepository(jdbc), repository));

        ApiException takenEmail = catchThrowableOfType(() -> iamService.register(new RegisterRequest(
                null, null, AuthRole.student, null, null, null, TAKEN_EMAIL, "000000", null, null, null)), ApiException.class);
        ApiException freshEmail = catchThrowableOfType(() -> iamService.register(new RegisterRequest(
                null, null, AuthRole.student, null, null, null, FRESH_EMAIL, "000000", null, null, null)), ApiException.class);

        assertThat(takenEmail.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(takenEmail.getMessage()).isEqualTo(freshEmail.getMessage());
        assertThat(takenEmail.getMessage()).isEqualTo("邮箱验证码无效或已过期。");

        // 用户名占位探测（修复前：无码即可 409「账号已存在。」）。
        ApiException usernameProbe = catchThrowableOfType(() -> iamService.register(new RegisterRequest(
                "taken-name", null, AuthRole.student, null, null, null, FRESH_EMAIL, "000000", null, null, null)), ApiException.class);
        assertThat(usernameProbe.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(usernameProbe.getMessage()).isEqualTo("邮箱验证码无效或已过期。");
    }

    @Test
    void validCodeStillReportsUsernameConflictAfterConsumingCode() {
        seedUserWithUsername("taken-name", "other@example.com");
        IamService iamService = new IamService(repository, new PasswordHashService(), service,
                new TwoFactorService(new TwoFactorRepository(jdbc), repository));
        service.sendRegistrationCode(new EmailVerificationCodeRequest(FRESH_EMAIL));
        String code = smtp.codes.get(0).code();

        ApiException conflict = catchThrowableOfType(() -> iamService.register(new RegisterRequest(
                "taken-name", null, AuthRole.student, null, null, null, FRESH_EMAIL, code, null, null, null)), ApiException.class);

        assertThat(conflict.status()).isEqualTo(HttpStatus.CONFLICT);
        assertThat(conflict.getMessage()).isEqualTo("账号已存在。");
        assertThat(consumedAt(FRESH_EMAIL)).isNotNull();
    }

    /* ══════════════════════ 夹具与查询 ══════════════════════ */

    private static void seedUser(String email) {
        jdbc.update("INSERT INTO app_user (id, username, status, email) VALUES (?, ?, 'ACTIVE', ?)",
                UUID.randomUUID(), email, email);
    }

    private static void seedUserWithUsername(String username, String email) {
        jdbc.update("INSERT INTO app_user (id, username, status, email) VALUES (?, ?, 'ACTIVE', ?)",
                UUID.randomUUID(), username, email);
    }

    private static long recordCount(String email) {
        Long count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM iam_email_verification_code WHERE email = ?", Long.class, email);
        return count == null ? 0L : count;
    }

    private static OffsetDateTime consumedAt(String email) {
        return jdbc.queryForObject(
                "SELECT consumed_at FROM iam_email_verification_code WHERE email = ? ORDER BY sent_at DESC LIMIT 1",
                OffsetDateTime.class, email);
    }

    private static int attempts(String email) {
        Integer value = jdbc.queryForObject(
                "SELECT attempts FROM iam_email_verification_code WHERE email = ? ORDER BY sent_at DESC LIMIT 1",
                Integer.class, email);
        return value == null ? 0 : value;
    }

    /** 录制桩：不出网，只记录「发了什么」，供断言两条路径唯一的差异（邮件正文）。 */
    static final class RecordingSmtpMailService extends SmtpMailService {
        record SentCode(String email, String code) {
        }

        final List<SentCode> codes = new ArrayList<>();
        final List<String> notices = new ArrayList<>();

        RecordingSmtpMailService() {
            super(null, null);
        }

        @Override
        public void sendVerificationCode(String email, String code, int expiresInMinutes) {
            codes.add(new SentCode(email, code));
        }

        @Override
        public void sendEmailAlreadyRegisteredNotice(String email) {
            notices.add(email);
        }
    }
}
