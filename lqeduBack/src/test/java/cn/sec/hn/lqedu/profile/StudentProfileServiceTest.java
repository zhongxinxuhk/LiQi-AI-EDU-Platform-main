package cn.sec.hn.lqedu.profile;

import cn.sec.hn.lqedu.course.CourseRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.iam.UserRecord;
import cn.sec.hn.lqedu.learning.LearningEventRecord;
import cn.sec.hn.lqedu.learning.LearningEventRepository;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

/**
 * {@link StudentProfileService} 单元测试。
 *
 * <p>重点锁定三件事：
 * ① <b>归属校验只有一个入口且越权不触达数据</b>；
 * ② <b>「尚无成绩」必须是 null 而不是 0</b> —— 两者在前端是完全不同的语义；
 * ③ <b>算不出来的量（GPA / 学分）必须如实声明未接入</b>，不用近似值冒充。
 */
@ExtendWith(MockitoExtension.class)
class StudentProfileServiceTest {

    @Mock
    private StudentProfileRepository repository;

    @Mock
    private LearningEventRepository learningEventRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private StudentProfileService service;

    private final UUID studentId = UUID.randomUUID();

    /* ── 归属校验 ── */

    @Test
    void summary_nullStudentId_throwsBadRequest() {
        assertThatThrownBy(() -> service.summary(null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void summary_unknownUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.summary(studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void summary_nonStudentUser_throwsNotFoundAndNeverReadsGrades() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(user("张老师")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.teacher));

        assertThatThrownBy(() -> service.summary(studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);

        // 越权请求不得触达任何成绩 / 轨迹查询
        verify(repository, never()).listCourseGrades(any());
        verify(learningEventRepository, never()).listRecent(any(), anyInt());
    }

    /* ── 成绩聚合口径 ── */

    @Test
    void summary_computesWeightedAverageAndCounts() {
        stubStudent();
        when(repository.listCourseGrades(studentId)).thenReturn(List.of(
                grade("AI101", "深度学习", 3, 3, "270.00", "300.00"),
                grade("AI102", "机器学习", 2, 1, "80.00", "100.00")));
        when(courseRepository.listCoursesForStudent(studentId)).thenReturn(List.of(course(), course(), course()));
        when(learningEventRepository.listRecent(eq(studentId), anyInt())).thenReturn(List.of());

        StudentProfileSummaryResponse response = service.summary(studentId);
        ScoreSummaryResponse score = response.score();

        // (270 + 80) / (300 + 100) × 100 = 87.50 —— 按满分加权，不是各课百分制再平均
        assertThat(score.averageScore()).isEqualByComparingTo("87.50");
        assertThat(score.gradedCourseCount()).isEqualTo(2);
        assertThat(score.enrolledCourseCount()).isEqualTo(3);
        assertThat(score.submissionCount()).isEqualTo(5);
        assertThat(score.gradedSubmissionCount()).isEqualTo(4);
        assertThat(score.pendingSubmissionCount()).isEqualTo(1);

        // 单门课均分
        assertThat(response.grades()).hasSize(2);
        assertThat(response.grades().get(0).averageScore()).isEqualByComparingTo("90.00");
        assertThat(response.grades().get(1).averageScore()).isEqualByComparingTo("80.00");
    }

    @Test
    void summary_withoutGradedWork_returnsNullAverageNotZero() {
        stubStudent();
        when(repository.listCourseGrades(studentId)).thenReturn(List.of(
                grade("AI103", "计算机视觉", 1, 0, "0", "0")));
        when(courseRepository.listCoursesForStudent(studentId)).thenReturn(List.of(course()));
        when(learningEventRepository.listRecent(eq(studentId), anyInt())).thenReturn(List.of());

        ScoreSummaryResponse score = service.summary(studentId).score();

        // 「尚无成绩」必须是 null：0 分与未评分是完全不同的两件事
        assertThat(score.averageScore()).isNull();
        assertThat(score.gradedCourseCount()).isZero();
        assertThat(score.submissionCount()).isEqualTo(1);
        assertThat(score.gradedSubmissionCount()).isZero();
        assertThat(score.pendingSubmissionCount()).isEqualTo(1);
    }

    @Test
    void summary_courseWithoutGrade_hasNullAverage() {
        stubStudent();
        when(repository.listCourseGrades(studentId)).thenReturn(List.of(
                grade("AI104", "自然语言处理", 2, 0, "0", "0")));
        when(courseRepository.listCoursesForStudent(studentId)).thenReturn(List.of());
        when(learningEventRepository.listRecent(eq(studentId), anyInt())).thenReturn(List.of());

        CourseGradeResponse course = service.summary(studentId).grades().get(0);

        assertThat(course.averageScore()).isNull();
        assertThat(course.gradedCount()).isZero();
        assertThat(course.submittedCount()).isEqualTo(2);
    }

    /* ── 诚实声明未接入能力 ── */

    @Test
    void summary_declaresGpaAndCreditGapsAsNotIntegrated() {
        stubStudent();
        when(repository.listCourseGrades(studentId)).thenReturn(List.of());
        when(courseRepository.listCoursesForStudent(studentId)).thenReturn(List.of());
        when(learningEventRepository.listRecent(eq(studentId), anyInt())).thenReturn(List.of());

        List<String> notIntegrated = service.summary(studentId).notIntegrated();

        assertThat(notIntegrated).isNotEmpty();
        // 全库没有学分字段也没有绩点规则 —— 必须如实声明，而不是给个近似值
        assertThat(notIntegrated.toString()).contains("GPA").contains("学分");
    }

    /* ── 学习轨迹映射 ── */

    @Test
    void summary_mapsKnownEventTypeToChineseLabel() {
        stubStudent();
        when(repository.listCourseGrades(studentId)).thenReturn(List.of());
        when(courseRepository.listCoursesForStudent(studentId)).thenReturn(List.of());
        OffsetDateTime occurredAt = OffsetDateTime.now();
        UUID courseId = UUID.randomUUID();
        when(learningEventRepository.listRecent(eq(studentId), anyInt())).thenReturn(List.of(
                new LearningEventRecord(UUID.randomUUID(), studentId, "ASSIGNMENT_SUBMITTED",
                        "ASSIGNMENT", UUID.randomUUID(), "第 8 章作业", courseId, "深度学习", occurredAt)));

        LearningEventResponse event = service.summary(studentId).events().get(0);

        assertThat(event.type()).isEqualTo("ASSIGNMENT_SUBMITTED");
        assertThat(event.label()).isEqualTo("提交作业");
        assertThat(event.objectTitle()).isEqualTo("第 8 章作业");
        assertThat(event.courseName()).isEqualTo("深度学习");
        assertThat(event.occurredAt()).isEqualTo(occurredAt);
    }

    @Test
    void summary_unrecognizedEventType_degradesLabelInsteadOfFailing() {
        stubStudent();
        when(repository.listCourseGrades(studentId)).thenReturn(List.of());
        when(courseRepository.listCoursesForStudent(studentId)).thenReturn(List.of());
        when(learningEventRepository.listRecent(eq(studentId), anyInt())).thenReturn(List.of(
                new LearningEventRecord(UUID.randomUUID(), studentId, "SOMETHING_REMOVED",
                        "ASSIGNMENT", UUID.randomUUID(), null, null, null, OffsetDateTime.now())));

        StudentProfileSummaryResponse response = service.summary(studentId);

        // 事件表是追加日志，旧类型必须降级展示，不能让整个学业档案接口 500
        assertThat(response.events()).hasSize(1);
        assertThat(response.events().get(0).type()).isEqualTo("SOMETHING_REMOVED");
        assertThat(response.events().get(0).label()).isNull();
        assertThat(response.events().get(0).objectTitle()).isNull();
    }

    /* ── 辅助 ── */

    private void stubStudent() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(user("李同学")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.student));
    }

    private UserRecord user(String displayName) {
        return new UserRecord(studentId, "stu01", null, null, null, null,
                displayName, null, null, null, null, null, "ACTIVE");
    }

    private CourseGradeRecord grade(String code, String name, int submitted, int graded,
                                    String scoreSum, String totalSum) {
        return new CourseGradeRecord(UUID.randomUUID(), code, name, submitted, graded,
                new BigDecimal(scoreSum), new BigDecimal(totalSum));
    }

    private CourseRecord course() {
        return new CourseRecord(UUID.randomUUID(), null, "C", "课程", null, "ACTIVE",
                null, null, null, 0, 0, 0);
    }
}
