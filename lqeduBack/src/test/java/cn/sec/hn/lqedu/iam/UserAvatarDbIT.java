package cn.sec.hn.lqedu.iam;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataIntegrityViolationException;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.catchThrowableOfType;

/**
 * 头像存储的真实数据库集成测试（P2）。
 *
 * <p>为什么需要它：upsert 覆盖 / 级联删除 / CHECK 兜底全部落在手写 SQL 上，
 * 把 Repository mock 掉验证不到任何真实语义。这里用免 Docker 的嵌入式 PG
 * 跑 V1..V27 全量迁移后直接对真库断言；所有夹具由用例在测试期写入，
 * 迁移不带种子数据（与 V14 / V24 / V26 同一口径）。
 */
class UserAvatarDbIT {

    private static final UUID USER_ID = UUID.fromString("22222222-2222-2222-2222-222222222222");
    private static final String USERNAME = "stu-avatar-it";

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static UserAvatarService service;

    private static int avatarRowsAtMigration;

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

        // 采样必须在写入任何夹具之前：V27 不允许自带本域的种子数据
        avatarRowsAtMigration = countAvatarRows();

        service = new UserAvatarService(new UserAvatarRepository(jdbc), new IamRepository(jdbc));
    }

    @BeforeEach
    void cleanTablesAndSeedUser() {
        jdbc.update("DELETE FROM sys_user_avatar");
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
    void migrationsCarryNoAvatarData() {
        assertThat(avatarRowsAtMigration).isZero();
    }

    /* ══════════════════════ 写入 / 覆盖 ══════════════════════ */

    @Test
    void uploadStoresSniffedTypeAndBytes() {
        byte[] png = pngBytes();

        UserAvatarResponse response = service.upload(USER_ID, png);

        assertThat(response.contentType()).isEqualTo(ImageSignature.PNG);
        assertThat(response.byteSize()).isEqualTo(png.length);
        assertThat(response.updatedAtEpochMillis()).isPositive();
        assertThat(countAvatarRows()).isEqualTo(1);

        UserAvatarRecord stored = service.find(USER_ID).orElseThrow();
        assertThat(stored.contentType()).isEqualTo(ImageSignature.PNG);
        assertThat(stored.byteSize()).isEqualTo(png.length);
        assertThat(stored.content()).isEqualTo(png);
    }

    @Test
    void reuploadReplacesSingleRowAndKeepsCreatedAt() {
        service.upload(USER_ID, pngBytes());
        OffsetDateTime createdAt = jdbc.queryForObject(
                "SELECT created_at FROM sys_user_avatar WHERE user_id = ?", OffsetDateTime.class, USER_ID);
        OffsetDateTime firstUpdatedAt = jdbc.queryForObject(
                "SELECT updated_at FROM sys_user_avatar WHERE user_id = ?", OffsetDateTime.class, USER_ID);

        byte[] jpeg = jpegBytes();
        UserAvatarResponse second = service.upload(USER_ID, jpeg);

        // 单行覆盖：不产生历史版本
        assertThat(countAvatarRows()).isEqualTo(1);
        UserAvatarRecord stored = service.find(USER_ID).orElseThrow();
        assertThat(stored.contentType()).isEqualTo(ImageSignature.JPEG);
        assertThat(stored.content()).isEqualTo(jpeg);

        OffsetDateTime secondUpdatedAt = jdbc.queryForObject(
                "SELECT updated_at FROM sys_user_avatar WHERE user_id = ?", OffsetDateTime.class, USER_ID);
        OffsetDateTime secondCreatedAt = jdbc.queryForObject(
                "SELECT created_at FROM sys_user_avatar WHERE user_id = ?", OffsetDateTime.class, USER_ID);
        // 首次上传时间保留、覆盖刷新 updated_at，且返回值与库内 updated_at 同源
        assertThat(secondCreatedAt).isEqualTo(createdAt);
        assertThat(secondUpdatedAt).isAfterOrEqualTo(firstUpdatedAt);
        assertThat(second.updatedAtEpochMillis()).isEqualTo(secondUpdatedAt.toInstant().toEpochMilli());
    }

    /* ══════════════════════ 校验拒绝（不落库） ══════════════════════ */

    @Test
    void rejectsOversizedBytesWithoutWriting() {
        byte[] oversized = new byte[UserAvatarService.MAX_AVATAR_BYTES + 1];
        System.arraycopy(pngBytes(), 0, oversized, 0, 4);

        ApiException exception = catchThrowableOfType(
                () -> service.upload(USER_ID, oversized), ApiException.class);

        assertThat(exception.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(countAvatarRows()).isZero();
    }

    @Test
    void rejectsNonImageBytesWithoutWriting() {
        ApiException exception = catchThrowableOfType(
                () -> service.upload(USER_ID, "plain text".getBytes()), ApiException.class);

        assertThat(exception.status()).isEqualTo(HttpStatus.BAD_REQUEST);
        assertThat(countAvatarRows()).isZero();
    }

    @Test
    void rejectsUnknownUserWithoutForeignKeyViolation() {
        ApiException exception = catchThrowableOfType(
                () -> service.upload(UUID.randomUUID(), pngBytes()), ApiException.class);

        assertThat(exception.status()).isEqualTo(HttpStatus.NOT_FOUND);
        assertThat(countAvatarRows()).isZero();
    }

    /* ══════════════════════ 级联与约束兜底 ══════════════════════ */

    @Test
    void deletingUserCascadesAvatar() {
        service.upload(USER_ID, pngBytes());
        assertThat(countAvatarRows()).isEqualTo(1);

        jdbc.update("DELETE FROM app_user WHERE id = ?", USER_ID);

        assertThat(countAvatarRows()).isZero();
    }

    @Test
    void databaseConstraintsBackstopOversizeAndUnknownType() {
        DataIntegrityViolationException oversize = catchThrowableOfType(() -> jdbc.update("""
                INSERT INTO sys_user_avatar (user_id, content_type, byte_size, content)
                VALUES (?, 'image/png', ?, ?)
                """, USER_ID, UserAvatarService.MAX_AVATAR_BYTES + 1, new byte[]{1}), DataIntegrityViolationException.class);
        DataIntegrityViolationException badType = catchThrowableOfType(() -> jdbc.update("""
                INSERT INTO sys_user_avatar (user_id, content_type, byte_size, content)
                VALUES (?, 'image/svg+xml', 1, ?)
                """, USER_ID, new byte[]{1}), DataIntegrityViolationException.class);

        assertThat(oversize).isNotNull();
        assertThat(badType).isNotNull();
        assertThat(countAvatarRows()).isZero();
    }

    /* ══════════════════════ 工具 ══════════════════════ */

    private static int countAvatarRows() {
        return jdbc.queryForObject("SELECT COUNT(*) FROM sys_user_avatar", Integer.class);
    }

    private static byte[] pngBytes() {
        return new byte[]{(byte) 0x89, 0x50, 0x4E, 0x47, 0x0D, 0x0A, 0x1A, 0x0A, 0x01, 0x02};
    }

    private static byte[] jpegBytes() {
        return new byte[]{(byte) 0xFF, (byte) 0xD8, (byte) 0xFF, (byte) 0xE0, 0x00, 0x10};
    }
}