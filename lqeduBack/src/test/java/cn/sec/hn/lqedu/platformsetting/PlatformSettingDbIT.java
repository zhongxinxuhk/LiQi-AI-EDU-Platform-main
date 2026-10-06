package cn.sec.hn.lqedu.platformsetting;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 平台设置的真实数据库集成测试（第 5 期第 4 子束）。
 *
 * <p>为什么需要它：upsert 的 {@code ON CONFLICT} 语义、JSONB 标量读写、
 * 清除（DELETE）与 CHECK 约束都是手写 SQL —— 单元测试把 Repository 全
 * mock 掉，验证不到「覆盖写会不会炸重复键、越界形状会不会打崩读取」。
 * 这里用免 Docker 的嵌入式 PG 16.9 真实跑 {@code V1..V19} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由用例在测试期写入，
 * 不进任何迁移脚本，也不写入任何被应用使用的库。
 */
class PlatformSettingDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static PlatformSettingService service;

    private static int rowsAtMigration;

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
        rowsAtMigration = countRows();

        service = new PlatformSettingService(new PlatformSettingRepository(jdbc));
    }

    @BeforeEach
    void cleanTable() {
        jdbc.update("DELETE FROM sys_platform_setting");
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    /* ══════════════════════════════════════════════════════════════════
       一、迁移与种子口径
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void migrationsCarryNoPlatformSettings() {
        assertThat(rowsAtMigration).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、保存 → 重新读库（不经过缓存），四组逐字段核对
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void updateSavesAllGroupsAndFreshReadSeesThem() {
        service.update(fullRequest());

        PlatformSettingsResponse reread = service.get();

        assertThat(reread.configured()).isTrue();
        assertThat(reread.basic().platformName()).isEqualTo("立德启 AI 实训平台");
        assertThat(reread.basic().platformUrl()).isEqualTo("https://edu.liqi.ai");
        assertThat(reread.basic().adminEmail()).isEqualTo("ops@liqi.ai");
        assertThat(reread.basic().icpNumber()).isEqualTo("湘ICP备00000000号");
        assertThat(reread.notifications().emailEnabled()).isTrue();
        assertThat(reread.notifications().smsEnabled()).isFalse();
        assertThat(reread.notifications().systemEnabled()).isTrue();
        assertThat(reread.security().sessionTimeoutMinutes()).isEqualTo(30);
        assertThat(reread.security().maxLoginAttempts()).isEqualTo(5);
        assertThat(reread.security().twoFactorEnabled()).isFalse();
        assertThat(reread.appearance().defaultTheme()).isEqualTo("dark");
        assertThat(reread.appearance().primaryColor()).isEqualTo("violet");
        assertThat(countRows()).isEqualTo(12);
    }

    /* ══════════════════════════════════════════════════════════════════
       三、覆盖写：ON CONFLICT 幂等更新，不产生重复行
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void upsertReplacesValueWithoutDuplicatingRow() {
        service.update(withTimeout(30));
        service.update(withTimeout(45));

        assertThat(service.get().security().sessionTimeoutMinutes()).isEqualTo(45);
        assertThat(countKey("security.sessionTimeoutMinutes")).isEqualTo(1);
    }

    /* ══════════════════════════════════════════════════════════════════
       四、清除：null / 空串删除行；显式 false 是真实值，保留行
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void clearingRemovesRowsWhileExplicitFalseStays() {
        service.update(fullRequest());

        service.update(new PlatformSettingsRequest(
                new PlatformSettingsRequest.BasicPayload(null, "", null, "  "),
                new PlatformSettingsRequest.NotificationPayload(null, null, Boolean.FALSE),
                new PlatformSettingsRequest.SecurityPayload(null, null, null),
                new PlatformSettingsRequest.AppearancePayload(null, null)));

        assertThat(countRows()).isEqualTo(1);
        PlatformSettingsResponse reread = service.get();
        assertThat(reread.configured()).isTrue();
        assertThat(reread.basic().platformName()).isEmpty();
        assertThat(reread.security().sessionTimeoutMinutes()).isNull();
        assertThat(reread.appearance().defaultTheme()).isNull();
        assertThat(reread.notifications().systemEnabled()).isFalse();
    }

    /* ══════════════════════════════════════════════════════════════════
       五、读取健壮性：越界枚举（人工改库）回落未配置，不打崩读取
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void storedOutOfRangeEnumFallsBackToUnconfigured() {
        jdbc.update("""
                INSERT INTO sys_platform_setting (setting_key, value)
                VALUES ('appearance.defaultTheme', '"neon"'::jsonb)
                """);

        assertThat(service.get().appearance().defaultTheme()).isNull();
    }

    /* ══════════════════════════════════════════════════════════════════
       六、约束：空键 / 非标量值一律拒绝
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void constraintsRejectBlankKeyAndNonScalarValue() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_platform_setting (setting_key, value)
                VALUES ('', '"x"'::jsonb)
                """)).isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_platform_setting (setting_key, value)
                VALUES ('basic.platformName', '["a"]'::jsonb)
                """)).isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_platform_setting (setting_key, value)
                VALUES ('basic.platformName', '{"a":1}'::jsonb)
                """)).isInstanceOf(DataAccessException.class);
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static PlatformSettingsRequest fullRequest() {
        return new PlatformSettingsRequest(
                new PlatformSettingsRequest.BasicPayload(
                        "立德启 AI 实训平台", "https://edu.liqi.ai", "ops@liqi.ai", "湘ICP备00000000号"),
                new PlatformSettingsRequest.NotificationPayload(true, false, true),
                new PlatformSettingsRequest.SecurityPayload(30, 5, false),
                new PlatformSettingsRequest.AppearancePayload("dark", "violet"));
    }

    private static PlatformSettingsRequest withTimeout(Integer minutes) {
        return new PlatformSettingsRequest(
                new PlatformSettingsRequest.BasicPayload(null, null, null, null),
                new PlatformSettingsRequest.NotificationPayload(null, null, null),
                new PlatformSettingsRequest.SecurityPayload(minutes, null, null),
                new PlatformSettingsRequest.AppearancePayload(null, null));
    }

    private static int countRows() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM sys_platform_setting", Integer.class);
        return count == null ? 0 : count;
    }

    private static int countKey(String key) {
        Integer count = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_platform_setting WHERE setting_key = ?", Integer.class, key);
        return count == null ? 0 : count;
    }
}
