package cn.sec.hn.lqedu.compliance;

import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 等保合规的真实数据库集成测试（第 5 期第 3 子束）。
 *
 * <p>为什么需要它：列表排序（sort_order / created_at）与汇总（FILTER 计数 +
 * 合规率分母）是手写 SQL —— 单元测试把 Repository 全 mock 掉，验证不到
 * 「排序稳不稳、FILTER 口径对不对」。这里用免 Docker 的嵌入式 PG 16.9
 * 真实跑 {@code V1..V18} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由本类在测试期用 JDBC 直接写入，
 * 不进任何迁移脚本，也不写入任何被应用使用的库。
 */
class ComplianceDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static ComplianceService service;

    private static int itemsAtMigration;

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
        itemsAtMigration = countOf();

        service = new ComplianceService(new ComplianceRepository(jdbc));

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
    void migrationsCarryNoDemoDataForComplianceItems() {
        assertThat(itemsAtMigration).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、列表：排序（sort_order 优先，created_at 兜底）与字段映射
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void listOrdersBySortOrderThenCreatedAtAndExposesFields() {
        List<ComplianceItemResponse> items = service.list().items();
        assertThat(items).extracting(ComplianceItemResponse::title)
                .containsExactly("冒烟项·身份鉴别", "冒烟项·访问控制", "冒烟项·数据备份", "冒烟项·等保三级");

        ComplianceItemResponse first = items.get(0);
        assertThat(first.category()).isEqualTo("IDENTITY");
        assertThat(first.status()).isEqualTo("PASSED");
        assertThat(first.description()).isEqualTo("统一身份认证与访问控制");
        assertThat(first.sortOrder()).isEqualTo(1);
        assertThat(service.list().total()).isEqualTo(4);
    }

    /* ══════════════════════════════════════════════════════════════════
       三、汇总：FILTER 计数与合规率
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void summaryCountsEachStatusAndComputesRate() {
        ComplianceSummaryResponse summary = service.summary();
        assertThat(summary.passed()).isEqualTo(2);
        assertThat(summary.partial()).isEqualTo(1);
        assertThat(summary.inProgress()).isEqualTo(1);
        assertThat(summary.total()).isEqualTo(4);
        assertThat(summary.ratePercent()).isEqualTo(50L);
    }

    /* ══════════════════════════════════════════════════════════════════
       四、约束：状态 / 分类取值
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void constraintsRejectInvalidStatusAndCategory() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_compliance_item (id, category, title, status)
                VALUES (?, 'IDENTITY', '非法状态', 'UNKNOWN')
                """, UUID.randomUUID())).isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO sys_compliance_item (id, category, title, status)
                VALUES (?, 'NOT_A_CATEGORY', '非法分类', 'PASSED')
                """, UUID.randomUUID())).isInstanceOf(DataAccessException.class);
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static void seedFixtures() {
        OffsetDateTime now = OffsetDateTime.now();
        insertItem("冒烟项·身份鉴别", "IDENTITY", "统一身份认证与访问控制", "PASSED", 1, now.minusHours(4));
        insertItem("冒烟项·访问控制", "IDENTITY", null, "PASSED", 1, now.minusHours(1));
        insertItem("冒烟项·数据备份", "DATA_SECURITY", "每日备份与恢复演练", "PARTIAL", 2, now.minusHours(3));
        insertItem("冒烟项·等保三级", "COMPLIANCE", null, "IN_PROGRESS", 3, now.minusHours(2));
    }

    private static void insertItem(String title, String category, String description,
                                   String status, int sortOrder, OffsetDateTime createdAt) {
        jdbc.update("""
                INSERT INTO sys_compliance_item
                    (id, category, title, description, status, sort_order, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), category, title, description, status, sortOrder,
                createdAt, createdAt);
    }

    private static int countOf() {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM sys_compliance_item", Integer.class);
        return count == null ? 0 : count;
    }
}
