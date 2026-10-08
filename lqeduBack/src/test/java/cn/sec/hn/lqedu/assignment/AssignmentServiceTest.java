package cn.sec.hn.lqedu.assignment;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRecord;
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
import static org.mockito.ArgumentMatchers.anyInt;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class AssignmentServiceTest {

    @Mock
    private AssignmentRepository repository;

    @Mock
    private CourseRepository courseRepository;

    @Mock
    private CourseCurriculumRepository curriculumRepository;

    @Mock
    private LearningEventRepository learningEventRepository;

    @InjectMocks
    private AssignmentService service;

    private final UUID courseId = UUID.randomUUID();
    private final UUID teacherId = UUID.randomUUID();
    private final UUID studentId = UUID.randomUUID();
    private final UUID assignmentId = UUID.randomUUID();
    private final UUID submissionId = UUID.randomUUID();

    private CourseRecord course() {
        return new CourseRecord(courseId, null, "AI101", "深度学习", null, "ACTIVE", null,
                OffsetDateTime.now(), OffsetDateTime.now(), 1, 1, 30);
    }

    private AssignmentRecord assignment(String status) {
        return new AssignmentRecord(assignmentId, courseId, null, null, "第一次作业", "HOMEWORK",
                "作业说明", BigDecimal.valueOf(100), OffsetDateTime.now().plusDays(7),
                status, teacherId, OffsetDateTime.now(), OffsetDateTime.now(), 0);
    }

    @Test
    void teacherPublishAssignment_foreignCourse_throwsForbidden() {
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment("DRAFT")));
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.teacherPublishAssignment(teacherId, assignmentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void teacherPublishAssignment_alreadyPublished_throwsBadRequest() {
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment("PUBLISHED")));
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(true);

        assertThatThrownBy(() -> service.teacherPublishAssignment(teacherId, assignmentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void studentSubmit_unauthorized_throwsForbidden() {
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment("PUBLISHED")));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(false);

        SubmissionUpsertRequest request = new SubmissionUpsertRequest("我的答案", null);

        assertThatThrownBy(() -> service.studentSubmit(studentId, assignmentId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void studentSubmit_unsafeFileUrl_throwsBadRequest() {
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment("PUBLISHED")));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);

        List<String> unsafe = List.of(
                "javascript:alert(1)",
                "data:text/html;base64,PHNjcmlwdD4=",
                "file:///etc/passwd",
                "//evil.example.com/a.pdf",
                "/uploads/../../etc/passwd",
                "https://user:pass@example.com/a.pdf",
                "https://example.com/a b.pdf");

        for (String fileUrl : unsafe) {
            assertThatThrownBy(() -> service.studentSubmit(
                    studentId, assignmentId, new SubmissionUpsertRequest("答案", fileUrl)))
                    .as("fileUrl=%s", fileUrl)
                    .isInstanceOf(ApiException.class)
                    .extracting(e -> ((ApiException) e).status())
                    .isEqualTo(HttpStatus.BAD_REQUEST);
        }
        verify(repository, never()).upsertSubmission(any(), any(), any(), any());
    }

    @Test
    void studentSubmit_safeFileUrls_passValidation() {
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment("PUBLISHED")));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);
        when(repository.upsertSubmission(eq(assignmentId), eq(studentId), any(), eq("SUBMITTED")))
                .thenReturn(new SubmissionRecord(submissionId, assignmentId, studentId, "张三",
                        "答案", null, "SUBMITTED", OffsetDateTime.now(), null, null, null, null));

        assertThat(service.studentSubmit(studentId, assignmentId,
                new SubmissionUpsertRequest("答案", "https://files.example.com/sub/1.pdf")).status())
                .isEqualTo("SUBMITTED");
        assertThat(service.studentSubmit(studentId, assignmentId,
                new SubmissionUpsertRequest("答案", "/uploads/submission-1.pdf")).status())
                .isEqualTo("SUBMITTED");
    }

    @Test
    void studentSubmit_afterDeadline_marksLate() {
        AssignmentRecord overdue = new AssignmentRecord(assignmentId, courseId, null, null, "作业", "HOMEWORK",
                null, BigDecimal.valueOf(100), OffsetDateTime.now().minusDays(1),
                "PUBLISHED", teacherId, OffsetDateTime.now(), OffsetDateTime.now(), 0);
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(overdue));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);
        when(repository.upsertSubmission(eq(assignmentId), eq(studentId), any(), eq("LATE")))
                .thenReturn(new SubmissionRecord(submissionId, assignmentId, studentId, "张三",
                        "答案", null, "LATE", OffsetDateTime.now(), null, null, null, null));

        SubmissionResponse response = service.studentSubmit(
                studentId, assignmentId, new SubmissionUpsertRequest("答案", null));

        assertThat(response.status()).isEqualTo("LATE");
        // 真实提交必须同时留下一条学习轨迹（第 3 期）
        verify(learningEventRepository).record(studentId, LearningEventType.ASSIGNMENT_SUBMITTED, assignmentId);
    }

    @Test
    void studentSubmit_draft_throwsBadRequest() {
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment("DRAFT")));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);

        SubmissionUpsertRequest request = new SubmissionUpsertRequest("答案", null);

        assertThatThrownBy(() -> service.studentSubmit(studentId, assignmentId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        // 提交被拒时不得留下轨迹事件：否则「学习轨迹」会记录从未发生的行为
        verify(learningEventRepository, never()).record(any(), any(), any());
    }

    @Test
    void studentListAssignments_unauthorized_throwsForbidden() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(false);

        assertThatThrownBy(() -> service.studentListAssignments(studentId, courseId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void teacherCreateAssignment_requiresTitle() {
        AssignmentUpsertRequest request = new AssignmentUpsertRequest(
                courseId, null, null, "  ", "HOMEWORK", null, null, null);

        assertThatThrownBy(() -> service.teacherCreateAssignment(teacherId, request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void studentGetSubmission_missing_returnsNull() {
        when(repository.findAssignmentById(assignmentId)).thenReturn(Optional.of(assignment("PUBLISHED")));
        when(curriculumRepository.studentAuthorizedForCourse(studentId, courseId)).thenReturn(true);
        when(repository.findSubmission(assignmentId, studentId)).thenReturn(Optional.empty());

        assertThat(service.studentGetSubmission(studentId, assignmentId)).isNull();
    }

    /* ── P0-3：教师作业列表越权修复 ── */

    @Test
    void teacherListAssignments_withoutCourse_scopesToTeacher() {
        when(repository.listAssignmentsForTeacher(teacherId, null, null, 20, 0)).thenReturn(List.of());
        when(repository.countAssignmentsForTeacher(teacherId, null, null)).thenReturn(0L);

        AssignmentPageResponse response = service.teacherListAssignments(teacherId, null, null, 1, 20);

        assertThat(response.items()).isEmpty();
        assertThat(response.total()).isZero();
        // 必须走教师范围查询，且绝不能回落到不受限的 listAssignments
        verify(repository).listAssignmentsForTeacher(teacherId, null, null, 20, 0);
        verify(repository, never()).listAssignments(any(), any(), anyInt(), anyInt());
    }

    @Test
    void teacherListAssignments_withoutTeacher_throwsBadRequest() {
        assertThatThrownBy(() -> service.teacherListAssignments(null, null, null, 1, 20))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void teacherListAssignments_foreignCourse_throwsForbidden() {
        when(courseRepository.findCourseById(courseId)).thenReturn(Optional.of(course()));
        when(courseRepository.teacherOwnsCourse(courseId, teacherId)).thenReturn(false);

        assertThatThrownBy(() -> service.teacherListAssignments(teacherId, courseId, null, 1, 20))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }
}