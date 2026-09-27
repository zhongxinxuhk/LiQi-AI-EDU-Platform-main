package cn.sec.hn.lqedu.schedule;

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

import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.ArgumentMatchers.isNull;
import static org.mockito.Mockito.when;

/**
 * {@link ScheduleService} 单元测试。
 *
 * <p>覆盖：周次参数校验、归属校验、映射正确性，以及「未接入」能力是否如实声明
 * （教学周历缺失不能让后端伪造一个「当前周」）。
 */
@ExtendWith(MockitoExtension.class)
class ScheduleServiceTest {

    @Mock
    private ScheduleRepository repository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private ScheduleService service;

    private final UUID studentId = UUID.randomUUID();

    private void stubStudent() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "stu01", null, null, null, null, "李同学", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.student));
    }

    private ScheduleSlotRecord slot() {
        return new ScheduleSlotRecord(
                UUID.randomUUID(), UUID.randomUUID(), "AI101", "深度学习原理与实践",
                UUID.randomUUID(), "人工智能 2401", UUID.randomUUID(), "张老师",
                1, 1, "A301", 1, 16);
    }

    @Test
    void studentSchedule_mapsRecordsAndPassesWeekThrough() {
        stubStudent();
        when(repository.listForStudent(studentId, 3)).thenReturn(List.of(slot()));

        StudentScheduleResponse response = service.studentSchedule(studentId, 3);

        assertThat(response.studentId()).isEqualTo(studentId);
        assertThat(response.week()).isEqualTo(3);
        assertThat(response.slots()).hasSize(1);

        ScheduleSlotResponse first = response.slots().get(0);
        assertThat(first.courseCode()).isEqualTo("AI101");
        assertThat(first.courseName()).isEqualTo("深度学习原理与实践");
        assertThat(first.className()).isEqualTo("人工智能 2401");
        assertThat(first.teacherName()).isEqualTo("张老师");
        assertThat(first.weekday()).isEqualTo(1);
        assertThat(first.period()).isEqualTo(1);
        assertThat(first.room()).isEqualTo("A301");
        assertThat(first.startWeek()).isEqualTo(1);
        assertThat(first.endWeek()).isEqualTo(16);
    }

    @Test
    void studentSchedule_withoutWeek_queriesAllSlots() {
        stubStudent();
        when(repository.listForStudent(studentId, null)).thenReturn(List.of());

        StudentScheduleResponse response = service.studentSchedule(studentId, null);

        // 不传周次 = 全部周次；不伪造「当前周」
        assertThat(response.week()).isNull();
        assertThat(response.slots()).isEmpty();
    }

    @Test
    void studentSchedule_outOfRangeWeek_throwsBadRequest() {
        stubStudent();

        assertThatThrownBy(() -> service.studentSchedule(studentId, 0))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("教学周次")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);

        assertThatThrownBy(() -> service.studentSchedule(studentId, 31))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void studentSchedule_declaresNotIntegratedCapabilities() {
        stubStudent();
        when(repository.listForStudent(eq(studentId), isNull())).thenReturn(List.of());

        StudentScheduleResponse response = service.studentSchedule(studentId, null);

        assertThat(response.notIntegrated()).isNotEmpty();
        assertThat(response.notIntegrated().toString()).contains("教学周历");
        assertThat(response.notIntegrated().toString()).contains("未维护");
    }

    @Test
    void studentSchedule_unknownUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.studentSchedule(studentId, 1))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentSchedule_nonStudentUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "t01", null, null, null, null, "张老师", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.teacher));

        assertThatThrownBy(() -> service.studentSchedule(studentId, 1))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentSchedule_nullStudentId_throwsBadRequest() {
        assertThatThrownBy(() -> service.studentSchedule(null, 1))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
