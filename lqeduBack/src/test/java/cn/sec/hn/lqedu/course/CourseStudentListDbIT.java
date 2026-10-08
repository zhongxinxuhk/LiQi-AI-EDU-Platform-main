package cn.sec.hn.lqedu.course;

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
 * 课程学生列表的真实数据库集成测试（P1-4：逐课查教师/班级的 N+1 收口）。
 *
 * <p>为什么需要它：listStudentCourses 改为「一次 IN 批量取教师/班级 + 按 course_id 分组装配」，
 * 分组正确性（不串课、排序保留、ACTIVE/REMOVED 过滤）只有真实 SQL 才能验证 ——
 * mock 掉 Repository 的单元测试验证不到 IN 列表语义。这里用免 Docker 的嵌入式 PG 16.9
 * 真实跑迁移；夹具由本类在测试期用 JDBC 写入，不进任何迁移脚本。
 */
class CourseStudentListDbIT {

    private static EmbeddedPostgres postgres;
    private static JdbcTemplate jdbc;
    private static CourseRepository repository;
    private static CourseService service;

    private static int coursesAtMigration;

    private static UUID teacherWang;
    private static UUID teacherLi;
    private static UUID studentYi;
    private static UUID studentEr;
    private static UUID classOne;
    private static UUID classTwo;
    private static UUID courseOne;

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

        coursesAtMigration = countOf("edu_course");
        repository = new CourseRepository(jdbc);
        service = new CourseService(repository);

        seedFixtures();
    }

    @AfterAll
    static void stopDatabase() throws Exception {
        if (postgres != null) {
            postgres.close();
        }
    }

    @Test
    void migrationsCarryNoDemoCourses() {
        assertThat(coursesAtMigration).isZero();
    }

    @Test
    void studentListBatchesRelationsWithoutCrossCourseLeakage() {
        List<CourseResponse> visible = service.listStudentCourses(studentYi);

        assertThat(visible).extracting(CourseResponse::name).containsExactly("课程二", "课程一");

        CourseResponse courseTwo = visible.get(0);
        CourseResponse courseOneResponse = visible.get(1);

        assertThat(courseTwo.teachers()).extracting(CourseTeacherResponse::name)
                .containsExactly("王老师");
        assertThat(courseTwo.classes()).extracting(CourseClassResponse::classId)
                .containsExactly(classOne, classTwo);

        assertThat(courseOneResponse.teachers()).extracting(CourseTeacherResponse::name)
                .containsExactly("王老师", "李老师");
        assertThat(courseOneResponse.classes()).extracting(CourseClassResponse::classId)
                .containsExactly(classOne);
        assertThat(courseOneResponse.teacherCount()).isEqualTo(2);
        assertThat(courseOneResponse.classCount()).isEqualTo(1);
    }

    @Test
    void studentListRespectsClassScopeAndRemovedRelations() {
        List<CourseResponse> visible = service.listStudentCourses(studentEr);

        assertThat(visible).extracting(CourseResponse::name).containsExactly("课程二");
        assertThat(visible.get(0).classes()).extracting(CourseClassResponse::classId)
                .containsExactly(classOne, classTwo);
    }

    @Test
    void boundedQueriesApplyLimitWithStableOrdering() {
        assertThat(repository.listCoursesByTeacher(teacherWang, 1))
                .extracting(CourseRecord::name).containsExactly("课程二");
        assertThat(repository.listCoursesForStudent(studentYi, 1))
                .extracting(CourseRecord::name).containsExactly("课程二");
        assertThat(repository.listCoursesByClass(classOne, 10))
                .extracting(CourseRecord::name).containsExactly("课程二", "课程一");
    }

    @Test
    void batchRelationLookupHandlesEmptyIdList() {
        assertThat(repository.listTeachersByCourseIds(List.of())).isEmpty();
        assertThat(repository.listClassesByCourseIds(List.of())).isEmpty();
    }

    /* 夹具 */

    private static void seedFixtures() {
        OffsetDateTime now = OffsetDateTime.now();
        teacherWang = insertUser("t-wang", "王老师");
        teacherLi = insertUser("t-li", "李老师");
        UUID teacherRemoved = insertUser("t-removed", "张老师");
        studentYi = insertUser("s-yi", "学生一");
        studentEr = insertUser("s-er", "学生二");
        classOne = insertClass("一班");
        classTwo = insertClass("二班");

        insertClassStudent(classOne, studentYi);
        insertClassStudent(classTwo, studentEr);

        courseOne = insertCourse("C-ONE", "课程一", now.minusHours(3));
        UUID courseTwo = insertCourse("C-TWO", "课程二", now.minusHours(2));
        UUID courseThree = insertCourse("C-HIDDEN", "课程三", now.minusHours(1));

        insertCourseTeacher(courseOne, teacherWang, "主讲", "ACTIVE", now.minusHours(3));
        insertCourseTeacher(courseOne, teacherLi, "助教", "ACTIVE", now.minusHours(2));
        insertCourseTeacher(courseOne, teacherRemoved, "助教", "REMOVED", now.minusHours(4));
        insertCourseTeacher(courseTwo, teacherWang, "主讲", "ACTIVE", now.minusHours(2));

        insertCourseClass(courseOne, classOne, "ACTIVE", now.minusHours(3));
        insertCourseClass(courseOne, classTwo, "REMOVED", now.minusHours(2));
        insertCourseClass(courseTwo, classOne, "ACTIVE", now.minusHours(2));
        insertCourseClass(courseTwo, classTwo, "ACTIVE", now.minusHours(1));
        insertCourseClass(courseThree, classTwo, "REMOVED", now.minusHours(1));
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

    private static void insertClassStudent(UUID classId, UUID studentId) {
        jdbc.update("""
                INSERT INTO edu_class_student (class_id, student_id, status)
                VALUES (?, ?, 'ACTIVE')
                """, classId, studentId);
    }

    private static UUID insertCourse(String code, String name, OffsetDateTime updatedAt) {
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO edu_course (id, code, name, created_at, updated_at)
                VALUES (?, ?, ?, ?, ?)
                """, id, code, name, updatedAt.minusDays(1), updatedAt);
        return id;
    }

    private static void insertCourseTeacher(UUID courseId, UUID teacherId, String roleLabel,
                                            String status, OffsetDateTime createdAt) {
        jdbc.update("""
                INSERT INTO edu_course_teacher (course_id, teacher_id, role_label, status, created_at)
                VALUES (?, ?, ?, ?, ?)
                """, courseId, teacherId, roleLabel, status, createdAt);
    }

    private static void insertCourseClass(UUID courseId, UUID classId, String status, OffsetDateTime createdAt) {
        jdbc.update("""
                INSERT INTO edu_course_class (course_id, class_id, status, created_at)
                VALUES (?, ?, ?, ?)
                """, courseId, classId, status, createdAt);
    }

    private static int countOf(String table) {
        Integer count = jdbc.queryForObject("SELECT COUNT(*) FROM " + table, Integer.class);
        return count == null ? 0 : count;
    }
}
