package cn.sec.hn.lqedu.analytics;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AnalyticsServiceTest {

    @Mock
    private AnalyticsRepository repository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseCurriculumRepository curriculumRepository;

    @InjectMocks
    private AnalyticsService service;

    private final UUID courseId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID assignmentId = UUID.randomUUID();

    private CourseRecord course() {
        return new CourseRecord(courseId, null, "AI101", "深度学习", null, "ACTIVE", null,
                OffsetDateTime.now(), OffsetDateTime.now(), 1, 1, 30);
    }

    @Test
    void gradebook_computesMissingCount() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);
        when(repository.countPublishedAssignments(courseId)).thenReturn(3L);
        when(repository.listGradebook(courseId)).thenReturn(List.of(
                new GradebookRow(studentId, "张三", "stu001", 1, 1, 0,
                        new BigDecimal("88.00"), 2, new BigDecimal("75.00"))));

        GradebookResponse response = service.gradebook(teacherId, courseId);

        assertThat(response.totalAssignments()).isEqualTo(3);
        assertThat(response.rows()).hasSize(1);
        assertThat(response.rows().get(0).missingCount()).isEqualTo(2);
        assertThat(response.rows().get(0).examGradedCount()).isEqualTo(2);
        assertThat(response.rows().get(0).examAverageScore()).isEqualByComparingTo("75.00");
    }

    @Test
    void gradebook_foreignCourse_throwsForbidden() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.gradebook(teacherId, courseId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void assignmentAnalytics_buildsOrderedBands() {
        AnalyticsRepository.AssignmentStatsRow stats = new AnalyticsRepository.AssignmentStatsRow(
                assignmentId, courseId, "作业", 10, 8,
                new BigDecimal("76.50"), new BigDecimal("95.00"), new BigDecimal("40.00"));
        when(repository.assignmentStats(assignmentId)).thenReturn(stats);
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);
        when(repository.scoreBands(assignmentId)).thenReturn(List.of(
                new AnalyticsRepository.BandRow("0-59", 2),
                new AnalyticsRepository.BandRow("80-89", 3)));

        AssignmentAnalyticsResponse response = service.assignmentAnalytics(teacherId, assignmentId);

        assertThat(response.bands()).hasSize(6);
        assertThat(response.bands().get(0).label()).isEqualTo("未评分");
        assertThat(response.bands().get(1).label()).isEqualTo("0-59");
        assertThat(response.bands().get(1).count()).isEqualTo(2);
        assertThat(response.bands().get(2).label()).isEqualTo("60-69");
        assertThat(response.bands().get(2).count()).isZero();
    }

    @Test
    void assignmentAnalytics_missingAssignment_throwsNotFound() {
        when(repository.assignmentStats(assignmentId)).thenThrow(new EmptyResultDataAccessException(1));

        assertThatThrownBy(() -> service.assignmentAnalytics(teacherId, assignmentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentAnalytics_unauthorized_throwsForbidden() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(false);

        assertThatThrownBy(() -> service.studentAnalytics(studentId, courseId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void studentAnalytics_computesAverage() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);
        when(repository.listStudentProgress(courseId, studentId)).thenReturn(List.of(
                new StudentCourseAnalyticsResponse.AssignmentProgress(
                        UUID.randomUUID(), "作业一", BigDecimal.valueOf(100), true, new BigDecimal("80.00"), "GRADED"),
                new StudentCourseAnalyticsResponse.AssignmentProgress(
                        UUID.randomUUID(), "作业二", BigDecimal.valueOf(100), true, new BigDecimal("90.00"), "GRADED"),
                new StudentCourseAnalyticsResponse.AssignmentProgress(
                        UUID.randomUUID(), "作业三", BigDecimal.valueOf(100), false, null, null)));

        StudentCourseAnalyticsResponse response = service.studentAnalytics(studentId, courseId);

        assertThat(response.submittedCount()).isEqualTo(2);
        assertThat(response.averageScore()).isEqualByComparingTo("85.00");
    }
}
