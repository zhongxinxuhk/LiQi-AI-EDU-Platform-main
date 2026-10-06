package cn.sec.hn.lqedu.alert;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * 告警中心的真实数据库集成测试（第 5 期）。
 *
 * <p>为什么需要它：列表过滤（级别 / 状态 / 关键词）、汇总计数（FILTER 聚合）与
 * 确认动作（条件 UPDATE + 处理人 JOIN）都是手写 {@code JdbcTemplate} SQL ——
 * 单元测试把 Repository 全 mock 掉，验证不到「SQL 能不能跑、口径对不对」。
 * 这里用免 Docker 的嵌入式 PG 16.9 真实跑 {@code V1..V16} 迁移，
 * 再用手工装配的真实 Repository / Service 断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由本类在测试期用 JDBC 直接写入，
 * 不进任何迁移脚本，也不写入任何被应用使用的库。写操作测试一律使用自带夹具
 * 并在 finally 中清理，测试间无顺序依赖。
 */
class AlertDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static AlertRepository repository;
    private static AlertService service;

    private static int alertsAtMigration;

    private static final UUID handlerId = UUID.randomUUID();
    private static final UUID secondActorId = UUID.randomUUID();

    private static UUID criticalActive;
    private static UUID warningActive;
    private static UUID infoResolved;
    private static UUID warningAcknowledged;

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

        // 必须在写入任何夹具之前采样：迁移不得自带本域的演示数据
        alertsAtMigration = countOf("sys_alert");

        repository = new AlertRepository(jdbc);
        service = new AlertService(repository);

        seedFixtures();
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
    void migrationsCarryNoDemoDataForAlerts() {
        assertThat(alertsAtMigration).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、列表：排序 / 过滤 / 分页
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void listOrdersByCreatedAtDescending() {
        List<AlertResponse> items = service.list(null, null, null, 1, 10).items();
        assertThat(items).extracting(AlertResponse::title)
                .containsExactly("最新警告", "已确认的警告", "严重：GPU 节点离线", "备份完成");
    }

    @Test
    void listFiltersBySeverityAndStatusAndKeyword() {
        assertThat(service.list(AlertSeverity.CRITICAL, null, null, 1, 10).items())
                .extracting(AlertResponse::title)
                .containsExactly("严重：GPU 节点离线");
        assertThat(service.list(null, AlertStatus.RESOLVED, null, 1, 10).items())
                .extracting(AlertResponse::title)
                .containsExactly("备份完成");
        assertThat(service.list(null, null, "gpu", 1, 10).items())
                .extracting(AlertResponse::title)
                .containsExactly("严重：GPU 节点离线");
        assertThat(service.list(AlertSeverity.WARNING, AlertStatus.ACTIVE, "警告", 1, 10).items())
                .extracting(AlertResponse::title)
                .containsExactly("最新警告");
    }

    @Test
    void listTotalAndPagingAreConsistent() {
        AlertPageResponse first = service.list(null, null, null, 1, 10);
        assertThat(first.total()).isEqualTo(4);
        assertThat(first.items()).hasSize(4);

        AlertPageResponse pageTwo = service.list(null, null, null, 2, 10);
        assertThat(pageTwo.total()).isEqualTo(4);
        assertThat(pageTwo.items()).isEmpty();
    }

    /* ══════════════════════════════════════════════════════════════════
       三、汇总计数（页面统计卡）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void summaryCountsBySeverityAndStatus() {
        AlertSummaryResponse summary = service.summary();
        assertThat(summary.critical()).isEqualTo(1);
        assertThat(summary.warning()).isEqualTo(2);
        assertThat(summary.info()).isEqualTo(1);
        assertThat(summary.active()).isEqualTo(2);
        assertThat(summary.acknowledged()).isEqualTo(1);
        assertThat(summary.resolved()).isEqualTo(1);
    }

    /* ══════════════════════════════════════════════════════════════════
       四、确认：状态流转与处理人（自带夹具 + finally 清理，测试间无顺序依赖）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void acknowledgeActiveAlertRecordsHandlerAndTime() {
        UUID target = insertAlert(AlertSeverity.CRITICAL, "确认动作测试", "测试源",
                AlertStatus.ACTIVE, null, OffsetDateTime.now().minusMinutes(30));
        try {
            AlertResponse acked = service.acknowledge(handlerId, target);
            assertThat(acked.status()).isEqualTo("ACKNOWLEDGED");
            assertThat(acked.handledByName()).isEqualTo("张老师");
            assertThat(acked.handledAt()).isNotNull();
        } finally {
            deleteAlert(target);
        }
    }

    @Test
    void acknowledgeTwiceKeepsFirstHandler() {
        UUID target = insertAlert(AlertSeverity.WARNING, "二次确认测试", "测试源",
                AlertStatus.ACTIVE, null, OffsetDateTime.now().minusMinutes(20));
        try {
            service.acknowledge(handlerId, target);
            AlertResponse second = service.acknowledge(secondActorId, target);
            assertThat(second.status()).isEqualTo("ACKNOWLEDGED");
            assertThat(second.handledByName()).isEqualTo("张老师");
        } finally {
            deleteAlert(target);
        }
    }

    @Test
    void acknowledgeResolvedAlertLeavesRecordUntouched() {
        AlertRecord before = repository.findById(infoResolved).orElseThrow();
        repository.acknowledge(infoResolved, handlerId);
        AlertRecord after = repository.findById(infoResolved).orElseThrow();
        assertThat(after.status()).isEqualTo(AlertStatus.RESOLVED);
        assertThat(after.handledBy()).isEqualTo(before.handledBy());
        assertThat(after.handledAt()).isEqualTo(before.handledAt());
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static void seedFixtures() {
        jdbc.update("""
                INSERT INTO app_user (id, username, display_name_zh)
                VALUES (?, 'zhang.laoshi', '张老师')
                """, handlerId);
        jdbc.update("""
                INSERT INTO app_user (id, username, display_name_zh)
                VALUES (?, 'li.laoshi', '李老师')
                """, secondActorId);

        OffsetDateTime now = OffsetDateTime.now();
        criticalActive = insertAlert(AlertSeverity.CRITICAL, "严重：GPU 节点离线", "GPU 调度器",
                AlertStatus.ACTIVE, null, now.minusHours(3));
        warningActive = insertAlert(AlertSeverity.WARNING, "最新警告", "存储监控",
                AlertStatus.ACTIVE, null, now.minusHours(1));
        warningAcknowledged = insertAlert(AlertSeverity.WARNING, "已确认的警告", "数据库监控",
                AlertStatus.ACKNOWLEDGED, handlerId, now.minusHours(2));
        infoResolved = insertAlert(AlertSeverity.INFO, "备份完成", "备份服务",
                AlertStatus.RESOLVED, handlerId, now.minusHours(4));
    }

    private static UUID insertAlert(AlertSeverity severity, String title, String source,
                                    AlertStatus status, UUID handledBy, OffsetDateTime createdAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO sys_alert (id, severity, title, source, status, handled_by, handled_at, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, id, severity.name(), title, source, status.name(), handledBy,
                handledBy == null ? null : createdAt.plusMinutes(5), createdAt);
        return id;
    }

    private static void deleteAlert(UUID id) {
        jdbc.update("DELETE FROM sys_alert WHERE id = ?", id);
    }

    private static int countOf(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }
}
