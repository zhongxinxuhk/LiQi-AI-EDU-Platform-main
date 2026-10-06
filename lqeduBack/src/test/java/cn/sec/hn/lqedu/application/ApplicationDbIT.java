package cn.sec.hn.lqedu.application;

import cn.sec.hn.lqedu.iam.IamRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.dao.DataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 申请模块的真实数据库集成测试（第 4 期子束 3）。
 *
 * <p>为什么需要它：审批中优先的排序、6 类枚举 CHECK、单级审批（stage 唯一）与
 * 级联 / 置空全是手写 SQL —— mock 掉 Repository 就验证不到。这里用免 Docker 的
 * 嵌入式 PG 16.9 真实跑 {@code V1..V22} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由用例在测试期写入，不进迁移脚本，
 * 也不写入任何被应用使用的库。
 */
class ApplicationDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static ApplicationService service;

    private record SeedSnapshot(int applications, int reviews) {
    }

    /** 迁移刚跑完、本类尚未写入任何夹具时的行数快照。 */
    private static SeedSnapshot seedAtMigration;

    @BeforeAll
    static void startDatabaseAndRunMigrations() throws Exception {
        // locale 钉成 C：与容器生产一致，避免中文 ORDER BY 随宿主机排序规则漂移。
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
        seedAtMigration = new SeedSnapshot(
                count("edu_application"),
                count("edu_application_review"));

        service = new ApplicationService(new ApplicationRepository(jdbc), new IamRepository(jdbc));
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
    void migrationsCarryNoApplicationData() {
        assertThat(seedAtMigration.applications()).isZero();
        assertThat(seedAtMigration.reviews()).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、列表：审批中优先 + 创建时间倒序（仅学生本人可见）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void list_sortsPendingFirstThenCreatedAtDesc() {
        UUID student = newStudent("app-sort-student");
        newApplication(student, "排序·已通过旧件", "COMPUTE_RESOURCE", "APPROVED", "-5 days");
        newApplication(student, "排序·审批中新件", "AI_TOOL", "PENDING", "-1 days");
        newApplication(student, "排序·驳回新件", "SECURITY", "REJECTED", "-2 days");
        newApplication(student, "排序·审批中旧件", "ENVIRONMENT", "PENDING", "-3 days");

        StudentApplicationsResponse response = service.studentApplications(student);

        // 申请列表按学生过滤（本人数据），无跨用例污染 —— 按完整顺序断言
        assertThat(response.applications()).extracting(ApplicationItemResponse::title)
                .containsExactly(
                        "排序·审批中新件",
                        "排序·审批中旧件",
                        "排序·驳回新件",
                        "排序·已通过旧件");
    }

    /* ══════════════════════════════════════════════════════════════════
       三、字段映射：6 类枚举、状态与创建时间
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void list_mapsAllSixCategoriesAndFields() {
        UUID student = newStudent("app-map-student");
        newApplication(student, "映射·算力", "COMPUTE_RESOURCE", "PENDING", "-1 days");
        newApplication(student, "映射·环境", "ENVIRONMENT", "APPROVED", "-2 days");
        newApplication(student, "映射·竞赛", "COMPETITION", "REJECTED", "-3 days");
        newApplication(student, "映射·AI", "AI_TOOL", "PENDING", "-4 days");
        newApplication(student, "映射·资源", "RESOURCE", "APPROVED", "-5 days");
        newApplication(student, "映射·安全", "SECURITY", "REJECTED", "-6 days");

        StudentApplicationsResponse response = service.studentApplications(student);

        assertThat(response.applications()).hasSize(6);
        assertThat(response.applications()).extracting(ApplicationItemResponse::category)
                .containsExactlyInAnyOrder(
                        "COMPUTE_RESOURCE", "ENVIRONMENT", "COMPETITION",
                        "AI_TOOL", "RESOURCE", "SECURITY");
        assertThat(response.applications()).allSatisfy(item -> {
            assertThat(item.id()).isNotNull();
            assertThat(item.title()).startsWith("映射·");
            assertThat(item.createdAt()).isNotNull();
            assertThat(item.status()).isIn("PENDING", "APPROVED", "REJECTED");
        });
    }

    /* ══════════════════════════════════════════════════════════════════
       四、约束：类别与状态枚举
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void constraints_rejectInvalidCategoryAndStatus() {
        UUID student = newStudent("app-constraint-student");

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_application (id, student_id, title, category)
                VALUES (?, ?, '非法类别申请', 'UNKNOWN')
                """, UUID.randomUUID(), student))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_application (id, student_id, title, category, status)
                VALUES (?, ?, '非法状态申请', 'AI_TOOL', 'WITHDRAWN')
                """, UUID.randomUUID(), student))
                .isInstanceOf(DataAccessException.class);
    }

    /* ══════════════════════════════════════════════════════════════════
       五、审批表：单级 stage 唯一、枚举、级联与置空
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void review_singleStageUniqueDecisionCascadeAndSetNull() {
        UUID student = newStudent("app-review-student");
        UUID reviewer = newStudent("app-review-reviewer");
        UUID application = newApplication(student, "审批约束申请", "COMPUTE_RESOURCE", "PENDING", "-1 days");

        // 单级审批：stage 固定 1，重复决策插不进去（升多级时同表追加 stage 2..N 行）
        UUID review = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO edu_application_review (id, application_id, reviewer_id, decision, comment)
                VALUES (?, ?, ?, 'APPROVED', '同意')
                """, review, application, reviewer);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_application_review (id, application_id, reviewer_id, decision)
                VALUES (?, ?, ?, 'REJECTED')
                """, UUID.randomUUID(), application, reviewer))
                .isInstanceOf(DataAccessException.class);

        // stage >= 1 与 decision 枚举
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_application_review (id, application_id, reviewer_id, stage, decision)
                VALUES (?, ?, ?, 0, 'APPROVED')
                """, UUID.randomUUID(), application, reviewer))
                .isInstanceOf(DataAccessException.class);
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_application_review (id, application_id, reviewer_id, stage, decision)
                VALUES (?, ?, ?, 2, 'MAYBE')
                """, UUID.randomUUID(), application, reviewer))
                .isInstanceOf(DataAccessException.class);

        // 审批人删除后结论保留、关联置空
        jdbc.update("DELETE FROM app_user WHERE id = ?", reviewer);
        assertThat(jdbc.queryForObject(
                "SELECT reviewer_id FROM edu_application_review WHERE id = ?", UUID.class, review))
                .isNull();

        // 申请删除后结论级联清理
        jdbc.update("DELETE FROM edu_application WHERE id = ?", application);
        assertThat(jdbc.queryForObject(
                "SELECT COUNT(*) FROM edu_application_review WHERE application_id = ?",
                Integer.class, application))
                .isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static int count(String table) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }

    private static UUID newUser(String username, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app_user (id, username, display_name_zh, status)
                VALUES (?, ?, ?, 'ACTIVE')
                """, id, username, "集成测试学生");
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)", id, role);
        return id;
    }

    private static UUID newStudent(String username) {
        return newUser(username, "student");
    }

    private static UUID newApplication(UUID studentId, String title, String category,
                                       String status, String createdOffset) {
        UUID id = UUID.randomUUID();
        jdbc.update("INSERT INTO edu_application"
                        + " (id, student_id, title, category, status, created_at)"
                        + " VALUES (?, ?, ?, ?, ?, NOW() + INTERVAL '" + createdOffset + "')",
                id, studentId, title, category, status);
        return id;
    }
}
