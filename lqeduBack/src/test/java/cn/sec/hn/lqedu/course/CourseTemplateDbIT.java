package cn.sec.hn.lqedu.course;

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
 * 课程模板的真实数据库集成测试（第 5 期第 2 子束）。
 *
 * <p>为什么需要它：章节数 / 实验数由 {@code chapters} JSONB 实时计算
 * （{@code jsonb_array_length} + {@code jsonb_array_elements} 聚合），是手写 SQL ——
 * 单元测试把 Repository 全 mock 掉，验证不到「JSON 结构口径对不对、排序稳不稳」。
 * 这里用免 Docker 的嵌入式 PG 16.9 真实跑 {@code V1..V17} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由本类在测试期用 JDBC 直接写入，
 * 不进任何迁移脚本，也不写入任何被应用使用的库。
 */
class CourseTemplateDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static CourseTemplateService service;

    private static int templatesAtMigration;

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
        templatesAtMigration = countOf("edu_course_template");

        service = new CourseTemplateService(new CourseTemplateRepository(jdbc));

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
    void migrationsCarryNoDemoDataForCourseTemplates() {
        assertThat(templatesAtMigration).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、列表：JSON 计数 / 排序 / 分页
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void listComputesCountsFromChaptersJson() {
        CourseTemplatePageResponse response = service.list(1, 10);
        assertThat(response.total()).isEqualTo(3);

        CourseTemplateResponse active = itemByName(response.items(), "冒烟模板·活跃");
        assertThat(active.chapterCount()).isEqualTo(2);
        assertThat(active.experimentCount()).isEqualTo(5);
        assertThat(active.usageCount()).isEqualTo(7);

        CourseTemplateResponse draft = itemByName(response.items(), "冒烟模板·草稿");
        assertThat(draft.chapterCount()).isZero();
        assertThat(draft.experimentCount()).isZero();
        assertThat(draft.usageCount()).isZero();
    }

    @Test
    void listOrdersByUpdatedAtDescending() {
        List<String> names = service.list(1, 10).items().stream()
                .map(CourseTemplateResponse::name)
                .toList();
        assertThat(names).containsExactly("冒烟模板·最新更新", "冒烟模板·活跃", "冒烟模板·草稿");
    }

    @Test
    void listPagingIsConsistent() {
        CourseTemplatePageResponse pageTwo = service.list(2, 10);
        assertThat(pageTwo.items()).isEmpty();
        assertThat(pageTwo.total()).isEqualTo(3);
    }

    /* ══════════════════════════════════════════════════════════════════
       三、约束：状态取值 / chapters 必须是数组
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void constraintsRejectInvalidStatusAndNonArrayChapters() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_course_template (id, name, status, chapters)
                VALUES (?, '非法状态', 'PUBLISHED', '[]'::jsonb)
                """, UUID.randomUUID())).isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_course_template (id, name, chapters)
                VALUES (?, '非法章节', '{"name": "不是数组"}'::jsonb)
                """, UUID.randomUUID())).isInstanceOf(DataAccessException.class);
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static void seedFixtures() {
        OffsetDateTime now = OffsetDateTime.now();
        insertTemplate("冒烟模板·活跃", "ACTIVE",
                "[{\"name\": \"第 1 章\", \"experiments\": 2}, {\"name\": \"第 2 章\", \"experiments\": 3}]",
                7, now.minusHours(1));
        insertTemplate("冒烟模板·草稿", "DRAFT", "[]", 0, now.minusHours(2));
        insertTemplate("冒烟模板·最新更新", "ACTIVE",
                "[{\"name\": \"第 1 章\", \"experiments\": 4}]", 0, now.minusMinutes(30));
    }

    private static void insertTemplate(String name, String status, String chaptersJson,
                                       int usageCount, OffsetDateTime updatedAt) {
        jdbc.update("""
                INSERT INTO edu_course_template (id, name, status, chapters, usage_count, created_at, updated_at)
                VALUES (?, ?, ?, ?::jsonb, ?, ?, ?)
                """, UUID.randomUUID(), name, status, chaptersJson, usageCount,
                updatedAt.minusDays(1), updatedAt);
    }

    private static CourseTemplateResponse itemByName(List<CourseTemplateResponse> items, String name) {
        return items.stream()
                .filter(item -> item.name().equals(name))
                .findFirst()
                .orElseThrow(() -> new AssertionError("未找到模板：" + name));
    }

    private static int countOf(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }
}
