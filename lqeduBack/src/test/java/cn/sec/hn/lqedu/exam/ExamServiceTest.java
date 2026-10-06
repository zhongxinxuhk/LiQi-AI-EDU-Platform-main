package cn.sec.hn.lqedu.exam;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.AuthRole;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.iam.UserRecord;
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
import static org.mockito.Mockito.when;

/**
 * {@link ExamService} 单元测试。
 *
 * <p>覆盖：记录 → 响应的映射（含学生视角状态）、归属校验，以及「未接入」能力
 * 是否如实声明（作答与判分链路未接入，不得由后端假装已生效）。
 */
@ExtendWith(MockitoExtension.class)
class ExamServiceTest {

    @Mock
    private ExamRepository repository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private ExamService service;

    private final UUID studentId = UUID.randomUUID();

    private void stubStudent() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "stu01", null, null, null, null, "李同学", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.student));
    }

    private static ExamRecord record(StudentExamStatus status, BigDecimal score) {
        return new ExamRecord(
                UUID.randomUUID(), "深度学习期末考试", 120, new BigDecimal("100.00"),
                OffsetDateTime.parse("2026-07-05T09:00:00+08:00"), score, status);
    }

    @Test
    void studentExams_mapsRecordsAndKeepsStudentStatus() {
        stubStudent();
        when(repository.listForStudent(studentId)).thenReturn(List.of(
                record(StudentExamStatus.IN_PROGRESS, null),
                record(StudentExamStatus.COMPLETED, new BigDecimal("87.00"))));

        StudentExamsResponse response = service.studentExams(studentId);

        assertThat(response.studentId()).isEqualTo(studentId);
        assertThat(response.exams()).hasSize(2);

        ExamItemResponse first = response.exams().get(0);
        assertThat(first.title()).isEqualTo("深度学习期末考试");
        assertThat(first.durationMinutes()).isEqualTo(120);
        assertThat(first.totalScore()).isEqualByComparingTo("100.00");
        assertThat(first.status()).isEqualTo("IN_PROGRESS");
        assertThat(first.score()).isNull();
        assertThat(first.startAt()).isEqualTo(OffsetDateTime.parse("2026-07-05T09:00:00+08:00"));

        ExamItemResponse second = response.exams().get(1);
        assertThat(second.status()).isEqualTo("COMPLETED");
        assertThat(second.score()).isEqualByComparingTo("87.00");
    }

    @Test
    void studentExams_returnsEmptyListWhenNoVisibleExam() {
        stubStudent();
        when(repository.listForStudent(studentId)).thenReturn(List.of());

        StudentExamsResponse response = service.studentExams(studentId);

        assertThat(response.exams()).isEmpty();
    }

    @Test
    void studentExams_declaresNotIntegratedCapabilities() {
        stubStudent();
        when(repository.listForStudent(studentId)).thenReturn(List.of());

        StudentExamsResponse response = service.studentExams(studentId);

        assertThat(response.notIntegrated()).hasSize(3);
        assertThat(response.notIntegrated()).allSatisfy(item -> assertThat(item).contains("未接入"));
    }

    @Test
    void studentExams_unknownUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.studentExams(studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentExams_nonStudentUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "t01", null, null, null, null, "张老师", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.teacher));

        assertThatThrownBy(() -> service.studentExams(studentId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("无法查看考试")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentExams_nullStudentId_throwsBadRequest() {
        assertThatThrownBy(() -> service.studentExams(null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
