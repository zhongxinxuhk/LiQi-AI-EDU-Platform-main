package cn.sec.hn.lqedu.competition;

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
 * 竞赛模块的真实数据库集成测试（第 4 期子束 2）。
 *
 * <p>为什么需要它：状态分组排序、报名唯一键、成员名单 JSONB 形状与各类 CHECK
 * 全是手写 SQL —— mock 掉 Repository 就验证不到。这里用免 Docker 的嵌入式
 * PG 16.9 真实跑 {@code V1..V21} 迁移断言。
 *
 * <p>不违反「建表可做，但不灌数据」：所有夹具由用例在测试期写入，不进迁移脚本，
 * 也不写入任何被应用使用的库。
 */
class CompetitionDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static CompetitionService service;

    private record SeedSnapshot(int competitions, int registrations, int works) {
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
                count("edu_competition"),
                count("edu_competition_registration"),
                count("edu_competition_work"));

        service = new CompetitionService(new CompetitionRepository(jdbc), new IamRepository(jdbc));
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
    void migrationsCarryNoCompetitionData() {
        assertThat(seedAtMigration.competitions()).isZero();
        assertThat(seedAtMigration.registrations()).isZero();
        assertThat(seedAtMigration.works()).isZero();
    }

    /* ══════════════════════════════════════════════════════════════════
       二、列表：状态分组（报名中 → 进行中 → 已结束）+ 截止时间升序（NULL 最后）
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void list_sortsByStatusThenDeadlineWithNullsLast() {
        UUID student = newStudent("comp-sort-student");
        newCompetition("排序·报名中早截止", "REGISTERING", 1, 3, "+30 days");
        newCompetition("排序·报名中晚截止", "REGISTERING", 1, 3, "+60 days");
        newCompetition("排序·报名中无截止", "REGISTERING", 1, 3, null);
        newCompetition("排序·进行中", "ONGOING", 1, 3, null);
        newCompetition("排序·已结束有截止", "ENDED", 1, 3, "+10 days");
        newCompetition("排序·已结束无截止", "ENDED", 1, 3, null);

        StudentCompetitionsResponse response = service.studentCompetitions(student);

        // 竞赛列表无过滤维度（全量可见），其他用例的夹具也会出现在结果里；
        // 这里只收敛本用例的「排序·」前缀，顺序断言不受跨用例数据影响。
        assertThat(response.competitions()).extracting(CompetitionItemResponse::title)
                .filteredOn(title -> title.startsWith("排序·"))
                .containsExactly(
                        "排序·报名中早截止",
                        "排序·报名中晚截止",
                        "排序·报名中无截止",
                        "排序·进行中",
                        "排序·已结束有截止",
                        "排序·已结束无截止");
    }

    /* ══════════════════════════════════════════════════════════════════
       三、约束：状态枚举 / 团队规模 / 报名唯一键 / JSONB 形状 / 评审列
       ══════════════════════════════════════════════════════════════════ */

    @Test
    void constraints_rejectInvalidStatusAndTeamSize() {
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_competition (id, title, status) VALUES (?, ?, 'DRAFT')
                """, UUID.randomUUID(), "非法状态竞赛"))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_competition (id, title, min_team_size, max_team_size)
                VALUES (?, ?, 0, 3)
                """, UUID.randomUUID(), "非法团队下限"))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_competition (id, title, min_team_size, max_team_size)
                VALUES (?, ?, 4, 3)
                """, UUID.randomUUID(), "团队上限小于下限"))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void registration_uniquePerCompetitionAndLeaderPlusJsonbShape() {
        UUID competition = newCompetition("报名约束竞赛", "REGISTERING", 1, 3, "+30 days");
        UUID leader = newStudent("comp-reg-leader");
        UUID registration = register(competition, leader, "[]");
        assertThat(registration).isNotNull();

        // 同一竞赛同一队长只能有一条报名（自动通过、无重报）
        assertThatThrownBy(() -> register(competition, leader, "[]"))
                .isInstanceOf(DataAccessException.class);

        // 成员名单必须是 JSON 数组
        assertThatThrownBy(() -> register(competition, newStudent("comp-reg-other"), "{\"a\":1}"))
                .isInstanceOf(DataAccessException.class);

        // 审核流后补：当前仅允许 REGISTERED
        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_competition_registration (id, competition_id, leader_id, status)
                VALUES (?, ?, ?, 'PENDING')
                """, UUID.randomUUID(), competition, newStudent("comp-reg-third")))
                .isInstanceOf(DataAccessException.class);
    }

    @Test
    void work_reviewColumnsAndRegistrationSetNull() {
        UUID competition = newCompetition("作品约束竞赛", "ONGOING", 1, 5, null);
        UUID leader = newStudent("comp-work-leader");
        UUID registration = register(competition, leader, "[]");
        UUID work = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO edu_competition_work (id, competition_id, registration_id, title, summary, score, rank, award)
                VALUES (?, ?, ?, '作品标题', '作品说明', 88.5, 1, '一等奖')
                """, work, competition, registration);

        // 报名删除（如退赛清理）后作品保留、关联置空
        jdbc.update("DELETE FROM edu_competition_registration WHERE id = ?", registration);
        assertThat(jdbc.queryForObject(
                "SELECT registration_id FROM edu_competition_work WHERE id = ?", UUID.class, work))
                .isNull();

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_competition_work (id, competition_id, title, rank)
                VALUES (?, ?, '非法排名作品', 0)
                """, UUID.randomUUID(), competition))
                .isInstanceOf(DataAccessException.class);

        assertThatThrownBy(() -> jdbc.update("""
                INSERT INTO edu_competition_work (id, competition_id, title, score)
                VALUES (?, ?, '负分作品', -1)
                """, UUID.randomUUID(), competition))
                .isInstanceOf(DataAccessException.class);
    }

    /* ══════════════════════════════════════════════════════════════════
       夹具
       ══════════════════════════════════════════════════════════════════ */

    private static int count(String table) {
        Integer value = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return value == null ? 0 : value;
    }

    private static UUID newUser(String username, String displayName, String role) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app_user (id, username, display_name_zh, status)
                VALUES (?, ?, ?, 'ACTIVE')
                """, id, username, displayName);
        jdbc.update("INSERT INTO app_user_role (user_id, role) VALUES (?, ?)", id, role);
        return id;
    }

    private static UUID newStudent(String username) {
        return newUser(username, "集成测试学生", "student");
    }

    private static UUID newTeacher(String username) {
        return newUser(username, "集成测试教师", "teacher");
    }

    private static UUID newCompetition(String title, String status, int minTeamSize,
                                       int maxTeamSize, String deadlineOffset) {
        UUID id = UUID.randomUUID();
        String deadline = deadlineOffset == null
                ? "NULL"
                : "NOW() + INTERVAL '" + deadlineOffset + "'";
        jdbc.update("INSERT INTO edu_competition"
                        + " (id, title, status, min_team_size, max_team_size, register_deadline, created_by)"
                        + " VALUES (?, ?, ?, ?, ?, " + deadline + ", ?)",
                id, title, status, minTeamSize, maxTeamSize, newTeacher("comp-owner-" + id));
        return id;
    }

    private static UUID register(UUID competitionId, UUID leaderId, String membersJson) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO edu_competition_registration (id, competition_id, leader_id, members)
                VALUES (?, ?, ?, ?::jsonb)
                """, id, competitionId, leaderId, membersJson);
        return id;
    }
}
