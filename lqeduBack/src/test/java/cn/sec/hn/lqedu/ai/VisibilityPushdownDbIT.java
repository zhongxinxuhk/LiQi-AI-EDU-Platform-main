package cn.sec.hn.lqedu.ai;

import cn.sec.hn.lqedu.ai.agent.AgentFlowRecord;
import cn.sec.hn.lqedu.ai.agent.AgentRepository;
import cn.sec.hn.lqedu.ai.agent.AgentService;
import cn.sec.hn.lqedu.ai.rag.KnowledgeBaseRecord;
import cn.sec.hn.lqedu.ai.rag.RagRepository;
import cn.sec.hn.lqedu.ai.rag.RagService;
import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import io.zonky.test.db.postgres.embedded.EmbeddedPostgres;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.AfterAll;
import org.junit.jupiter.api.BeforeAll;
import org.junit.jupiter.api.Test;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;
import java.time.OffsetDateTime;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * RAG 知识库 / Agent 流程可见性下推的真实数据库集成测试（P1-4）。
 *
 * <p>为什么需要它：listForStudent / listForTeacher 从「先取全表 + 逐行授权查询」
 * 改为单条 SQL 下推（EXISTS 关联授权表 + CASE 保持「本人优先」排序）。可见性三分支、
 * 状态过滤、排序语义只在真实 SQL 上成立 —— mock 掉 Repository 的单元测试验证不到。
 * 这里用免 Docker 的嵌入式 PG 16.9 真实跑迁移，夹具由本类在测试期用 JDBC 写入。
 */
class VisibilityPushdownDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static RagService ragService;
    private static AgentService agentService;

    private static int knowledgeBasesAtMigration;
    private static int flowsAtMigration;

    private static UUID teacherOne;
    private static UUID teacherTwo;
    private static UUID studentAuthorized;
    private static UUID studentNoClass;
    private static UUID studentPending;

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

        knowledgeBasesAtMigration = countOf("rag_knowledge_base");
        flowsAtMigration = countOf("ai_agent_flow");

        CourseRepository courseRepository = new CourseRepository(jdbc);
        CourseCurriculumRepository curriculumRepository = new CourseCurriculumRepository(jdbc);
        ragService = new RagService(new RagRepository(jdbc), courseRepository, curriculumRepository);
        agentService = new AgentService(new AgentRepository(jdbc), courseRepository, curriculumRepository);

        seedFixtures();
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    @Test
    void migrationsCarryNoDemoDataForVisibilityDomains() {
        assertThat(knowledgeBasesAtMigration).isZero();
        assertThat(flowsAtMigration).isZero();
    }

    @Test
    void ragStudentVisibilityPushedDownToSingleQuery() {
        assertThat(ragService.listForStudent(studentAuthorized))
                .extracting(KnowledgeBaseRecord::name)
                .containsExactly("知识库·个人S1", "知识库·课程一T1", "知识库·课程一T2", "知识库·公开");
        assertThat(ragService.listForStudent(studentNoClass))
                .extracting(KnowledgeBaseRecord::name)
                .containsExactly("知识库·公开");
        assertThat(ragService.listForStudent(studentPending))
                .extracting(KnowledgeBaseRecord::name)
                .containsExactly("知识库·公开");
    }

    @Test
    void ragTeacherVisibilityKeepsOwnFirstOrdering() {
        assertThat(ragService.listForTeacher(teacherOne))
                .extracting(KnowledgeBaseRecord::name)
                .containsExactly("知识库·公开归档", "知识库·课程一T1", "知识库·公开", "知识库·课程一T2");
        assertThat(ragService.listForTeacher(teacherTwo))
                .extracting(KnowledgeBaseRecord::name)
                .containsExactly("知识库·课程三T2", "知识库·课程二T2", "知识库·课程一T2");
    }

    @Test
    void agentStudentVisibilityFiltersPublishedAndAuthorization() {
        assertThat(agentService.listForStudent(studentAuthorized))
                .extracting(AgentFlowRecord::name)
                .containsExactly("流程·全局", "流程·课程一T2", "流程·课程一T1");
        assertThat(agentService.listForStudent(studentNoClass))
                .extracting(AgentFlowRecord::name)
                .containsExactly("流程·全局");
        assertThat(agentService.listForStudent(studentPending))
                .extracting(AgentFlowRecord::name)
                .containsExactly("流程·全局");
    }

    @Test
    void agentTeacherVisibilityKeepsOwnFirstOrdering() {
        assertThat(agentService.listForTeacher(teacherOne))
                .extracting(AgentFlowRecord::name)
                .containsExactly("流程·课程一T1", "流程·草稿T1", "流程·课程一T2");
        assertThat(agentService.listForTeacher(teacherTwo))
                .extracting(AgentFlowRecord::name)
                .containsExactly("流程·全局", "流程·课程三T2", "流程·课程二T2", "流程·课程一T2");
    }

    /* 夹具 */

    private static void seedFixtures() {
        OffsetDateTime now = OffsetDateTime.now();
        teacherOne = insertUser("t-one", "教师一");
        teacherTwo = insertUser("t-two", "教师二");
        studentAuthorized = insertUser("s-auth", "学生一");
        studentNoClass = insertUser("s-none", "学生二");
        studentPending = insertUser("s-pending", "学生三");

        UUID classOne = insertClass("一班");
        UUID classTwo = insertClass("二班");
        insertClassStudent(classOne, studentAuthorized, "ACTIVE");
        insertClassStudent(classOne, studentPending, "INVITED_PENDING_STUDENT");
        insertClassStudent(classTwo, studentNoClass, "ACTIVE");

        UUID courseOne = insertCourse("K-ONE", "课程一");
        UUID courseTwo = insertCourse("K-TWO", "课程二");
        UUID courseRemoved = insertCourse("K-REMOVED", "课程三");
        insertCourseTeacher(courseOne, teacherOne, "ACTIVE");
        insertCourseTeacher(courseTwo, teacherTwo, "ACTIVE");
        insertCourseTeacher(courseRemoved, teacherOne, "REMOVED");
        insertCourseClass(courseOne, classOne, "ACTIVE");

        insertKb("知识库·公开", "PUBLIC", null, teacherOne, "ACTIVE", now.minusHours(6));
        insertKb("知识库·课程一T2", "COURSE", courseOne, teacherTwo, "ACTIVE", now.minusHours(5));
        insertKb("知识库·课程二T2", "COURSE", courseTwo, teacherTwo, "ACTIVE", now.minusMinutes(270));
        insertKb("知识库·课程三T2", "COURSE", courseRemoved, teacherTwo, "ACTIVE", now.minusHours(4));
        insertKb("知识库·课程一T1", "COURSE", courseOne, teacherOne, "ACTIVE", now.minusHours(3));
        insertKb("知识库·公开归档", "PUBLIC", null, teacherOne, "ARCHIVED", now.minusHours(2));
        insertKb("知识库·个人S1", "PERSONAL", null, studentAuthorized, "ACTIVE", now.minusHours(1));

        insertFlow("流程·草稿T1", "DRAFT", null, teacherOne, now.minusHours(6));
        insertFlow("流程·课程一T1", "PUBLISHED", courseOne, teacherOne, now.minusHours(5));
        insertFlow("流程·课程一T2", "PUBLISHED", courseOne, teacherTwo, now.minusHours(4));
        insertFlow("流程·课程二T2", "PUBLISHED", courseTwo, teacherTwo, now.minusHours(3));
        insertFlow("流程·课程三T2", "PUBLISHED", courseRemoved, teacherTwo, now.minusHours(2));
        insertFlow("流程·全局", "PUBLISHED", null, teacherTwo, now.minusHours(1));
    }

    private static UUID insertUser(String username, String displayZh) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO app_user (id, username, display_name_zh)
                VALUES (?, ?, ?)
                """, id, username, displayZh);
        return id;
    }

    private static UUID insertClass(String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO edu_class (id, name)
                VALUES (?, ?)
                """, id, name);
        return id;
    }

    private static void insertClassStudent(UUID classId, UUID studentId, String status) {
        jdbc.update("""
                INSERT INTO edu_class_student (class_id, student_id, status)
                VALUES (?, ?, ?)
                """, classId, studentId, status);
    }

    private static UUID insertCourse(String code, String name) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO edu_course (id, code, name)
                VALUES (?, ?, ?)
                """, id, code, name);
        return id;
    }

    private static void insertCourseTeacher(UUID courseId, UUID teacherId, String status) {
        jdbc.update("""
                INSERT INTO edu_course_teacher (course_id, teacher_id, role_label, status)
                VALUES (?, ?, '主讲', ?)
                """, courseId, teacherId, status);
    }

    private static void insertCourseClass(UUID courseId, UUID classId, String status) {
        jdbc.update("""
                INSERT INTO edu_course_class (course_id, class_id, status)
                VALUES (?, ?, ?)
                """, courseId, classId, status);
    }

    private static void insertKb(String name, String scope, UUID courseId, UUID ownerId,
                                 String status, OffsetDateTime createdAt) {
        jdbc.update("""
                INSERT INTO rag_knowledge_base (id, name, scope, course_id, owner_id, status, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), name, scope, courseId, ownerId, status, createdAt);
    }

    private static void insertFlow(String name, String status, UUID courseId, UUID createdBy,
                                   OffsetDateTime updatedAt) {
        jdbc.update("""
                INSERT INTO ai_agent_flow (id, name, status, course_id, created_by, updated_at)
                VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), name, status, courseId, createdBy, updatedAt);
    }

    private static int countOf(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }
}
