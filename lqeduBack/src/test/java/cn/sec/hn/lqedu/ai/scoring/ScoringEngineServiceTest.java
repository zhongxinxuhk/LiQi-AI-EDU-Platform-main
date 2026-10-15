package cn.sec.hn.lqedu.ai.scoring;

import cn.sec.hn.lqedu.assignment.SubmissionRecord;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.grading.GradingRepository;
import cn.sec.hn.lqedu.grading.GradingService;
import cn.sec.hn.lqedu.iam.ApiException;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.math.BigDecimal;
import java.time.OffsetDateTime;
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
class ScoringEngineServiceTest {

    @Mock
    private ScoringJobRepository repository;

    @Mock
    private GradingRepository gradingRepository;


    @Mock
    private CourseRepository courseRepository;

    @InjectMocks
    private ScoringEngineService service;

    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID courseId = UUID.randomUUID();
    private final UUID assignmentId = UUID.randomUUID();
    private final UUID submissionId = UUID.randomUUID();

    private GradingRepository.SubmissionContext context() {
        SubmissionRecord submission = new SubmissionRecord(submissionId, assignmentId, studentId, "张三",
                "x".repeat(400), null, "SUBMITTED", OffsetDateTime.now(), null, null, null, null);
        return new GradingRepository.SubmissionContext(submission, BigDecimal.valueOf(100), courseId);
    }

    @Test
    void enqueue_foreignTeacher_throwsForbidden() {
        when(gradingRepository.findSubmissionContext(submissionId)).thenReturn(Optional.of(context()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.enqueue(teacherId, submissionId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(repository, never()).create(any(), any(), any());
    }

    @Test
    void enqueue_unavailableDoesNotCreateSuccessfulJob() {
        when(gradingRepository.findSubmissionContext(submissionId)).thenReturn(Optional.of(context()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);
        assertThatThrownBy(() -> service.enqueue(teacherId, submissionId))
                .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        org.mockito.Mockito.verifyNoInteractions(repository);
    }

    @Test
    void getJob_missing_throwsNotFound() {
        UUID jobId = UUID.randomUUID();
        when(repository.findById(jobId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.getJob(teacherId, jobId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }
}