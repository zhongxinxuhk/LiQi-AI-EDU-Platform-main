package cn.sec.hn.lqedu.competition;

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

import java.time.OffsetDateTime;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.Mockito.when;

/**
 * {@link CompetitionService} 单元测试。
 *
 * <p>覆盖：记录 → 响应的映射（团队规模 / 报名截止）、归属校验，以及「未接入」能力
 * 是否如实声明（报名与评审链路未接入，不得由后端假装已生效）。
 */
@ExtendWith(MockitoExtension.class)
class CompetitionServiceTest {

    @Mock
    private CompetitionRepository repository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private CompetitionService service;

    private final UUID studentId = UUID.randomUUID();

    private void stubStudent() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "stu01", null, null, null, null, "李同学", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.student));
    }

    private static CompetitionRecord record(CompetitionStatus status, int min, int max,
                                            OffsetDateTime deadline) {
        return new CompetitionRecord(
                UUID.randomUUID(), "全国大学生 AI 创新大赛", "面向全国高校学生的 AI 创新应用竞赛",
                status, min, max, deadline);
    }

    @Test
    void studentCompetitions_mapsRecordsIncludingTeamSizeAndDeadline() {
        stubStudent();
        when(repository.listAll()).thenReturn(List.of(
                record(CompetitionStatus.REGISTERING, 3, 5,
                        OffsetDateTime.parse("2026-07-15T23:59:59+08:00")),
                record(CompetitionStatus.ENDED, 1, 1, null)));

        StudentCompetitionsResponse response = service.studentCompetitions(studentId);

        assertThat(response.studentId()).isEqualTo(studentId);
        assertThat(response.competitions()).hasSize(2);

        CompetitionItemResponse first = response.competitions().get(0);
        assertThat(first.title()).isEqualTo("全国大学生 AI 创新大赛");
        assertThat(first.description()).isEqualTo("面向全国高校学生的 AI 创新应用竞赛");
        assertThat(first.status()).isEqualTo("REGISTERING");
        assertThat(first.minTeamSize()).isEqualTo(3);
        assertThat(first.maxTeamSize()).isEqualTo(5);
        assertThat(first.registerDeadline())
                .isEqualTo(OffsetDateTime.parse("2026-07-15T23:59:59+08:00"));

        CompetitionItemResponse second = response.competitions().get(1);
        assertThat(second.status()).isEqualTo("ENDED");
        assertThat(second.minTeamSize()).isEqualTo(1);
        assertThat(second.maxTeamSize()).isEqualTo(1);
        assertThat(second.registerDeadline()).isNull();
    }

    @Test
    void studentCompetitions_returnsEmptyListWhenNoCompetition() {
        stubStudent();
        when(repository.listAll()).thenReturn(List.of());

        StudentCompetitionsResponse response = service.studentCompetitions(studentId);

        assertThat(response.competitions()).isEmpty();
    }

    @Test
    void studentCompetitions_declaresNotIntegratedCapabilities() {
        stubStudent();
        when(repository.listAll()).thenReturn(List.of());

        StudentCompetitionsResponse response = service.studentCompetitions(studentId);

        assertThat(response.notIntegrated()).hasSize(3);
        assertThat(response.notIntegrated()).allSatisfy(item -> assertThat(item).contains("未接入"));
    }

    @Test
    void studentCompetitions_unknownUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.studentCompetitions(studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentCompetitions_nonStudentUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "t01", null, null, null, null, "张老师", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.teacher));

        assertThatThrownBy(() -> service.studentCompetitions(studentId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("无法查看竞赛")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentCompetitions_nullStudentId_throwsBadRequest() {
        assertThatThrownBy(() -> service.studentCompetitions(null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("缺少学生 ID")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
