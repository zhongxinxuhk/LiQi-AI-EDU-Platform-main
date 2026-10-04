package cn.sec.hn.lqedu.grading;

import cn.sec.hn.lqedu.assignment.AssignmentRecord;
import cn.sec.hn.lqedu.assignment.AssignmentRepository;
import cn.sec.hn.lqedu.assignment.SubmissionRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.learning.LearningEventRepository;
import cn.sec.hn.lqedu.learning.LearningEventType;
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
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class GradingServiceTest {

    @Mock
    private GradingRepository repository;

    @Mock
    private AssignmentRepository assignmentRepository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private LearningEventRepository learningEventRepository;

    @InjectMocks
    private GradingService service;

    private final UUID teacherId = UUID.randomUUID();
    private final UUID courseId = UUID.randomUUID();
    private final UUID assignmentId = UUID.randomUUID();
    private final UUID submissionId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();

    @Test
    void mockScore_scalesByContentLength() {
        BigDecimal total = BigDecimal.valueOf(100);
        assertThat(service.mockScore(null, total)).isEqualByComparingTo("0.00");
        assertThat(service.mockScore("", total)).isEqualByComparingTo("0.00");
        assertThat(service.mockScore("x".repeat(250), total)).isEqualByComparingTo("50.00");
        assertThat(service.mockScore("x".repeat(500), total)).isEqualByComparingTo("100.00");
        assertThat(service.mockScore("x".repeat(2000), total)).isEqualByComparingTo("100.00");
    }

    @Test
    void manualGrade_foreignCourse_throwsForbidden() {
        var context = context();
        when(repository.findSubmissionContext(submissionId)).thenReturn(Optional.of(context));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        GradeSubmissionRequest request = new GradeSubmissionRequest(BigDecimal.valueOf(85), "不错");

        assertThatThrownBy(() -> service.manualGrade(teacherId, submissionId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(repository, never()).updateSubmissionGrade(any(), any(), any(), any());
    }

    @Test
    void manualGrade_scoreOutOfRange_throwsBadRequest() {
        when(repository.findSubmissionContext(submissionId)).thenReturn(Optional.of(context()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);

        GradeSubmissionRequest request = new GradeSubmissionRequest(BigDecimal.valueOf(150), null);

        assertThatThrownBy(() -> service.manualGrade(teacherId, submissionId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void manualGrade_updatesSubmissionAndRecords() {
        when(repository.findSubmissionContext(submissionId)).thenReturn(Optional.of(context()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);
        when(repository.recordGrading(submissionId, "MANUAL", new BigDecimal("88.00"), "很好"))
                .thenReturn(new GradingRecord(UUID.randomUUID(), submissionId, "MANUAL",
                        new BigDecimal("88.00"), "很好", "SUCCEEDED",
                        OffsetDateTime.now(), OffsetDateTime.now()));

        GradingResponse response = service.manualGrade(
                teacherId, submissionId, new GradeSubmissionRequest(BigDecimal.valueOf(88), "很好"));

        assertThat(response.mode()).isEqualTo("MANUAL");
        assertThat(response.score()).isEqualByComparingTo("88.00");
        verify(repository).updateSubmissionGrade(submissionId, new BigDecimal("88.00"), "很好", teacherId);
        // 评分动作记在「提交者」名下
        verify(learningEventRepository).record(studentId, LearningEventType.ASSIGNMENT_GRADED, assignmentId);
    }

    @Test
    void autoGradeAssignment_gradesEachUngradedSubmission() {
        AssignmentRecord assignment = new AssignmentRecord(assignmentId, courseId, null, null, "作业",
                "HOMEWORK", null, BigDecimal.valueOf(100), null, "PUBLISHED", teacherId,
                OffsetDateTime.now(), OffsetDateTime.now(), 2);
        SubmissionRecord submission = new SubmissionRecord(submissionId, assignmentId, studentId, "张三",
                "x".repeat(400), null, "SUBMITTED", OffsetDateTime.now(), null, null, null, null);
        when(assignmentRepository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);
        when(repository.listUngradedSubmissions(assignmentId)).thenReturn(List.of(submission));
        when(repository.recordGrading(eq(submissionId), eq("AUTO"), any(), any()))
                .thenReturn(new GradingRecord(UUID.randomUUID(), submissionId, "AUTO",
                        new BigDecimal("80.00"), null, "SUCCEEDED",
                        OffsetDateTime.now(), OffsetDateTime.now()));

        List<GradingResponse> responses = service.autoGradeAssignment(teacherId, assignmentId);

        assertThat(responses).hasSize(1);
        assertThat(responses.get(0).score()).isEqualByComparingTo("80.00");
        verify(repository).updateSubmissionGrade(eq(submissionId), eq(new BigDecimal("80.00")), any(), eq(teacherId));
        verify(learningEventRepository).record(studentId, LearningEventType.ASSIGNMENT_GRADED, assignmentId);
    }

    private GradingRepository.SubmissionContext context() {
        SubmissionRecord submission = new SubmissionRecord(submissionId, assignmentId, studentId, "张三",
                "答案", null, "SUBMITTED", OffsetDateTime.now(), null, null, null, null);
        return new GradingRepository.SubmissionContext(submission, BigDecimal.valueOf(100), courseId);
    }
}