package cn.sec.hn.lqedu.application;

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
 * {@link ApplicationService} 单元测试。
 *
 * <p>覆盖：记录 → 响应的映射（6 类枚举 / 状态 / 创建时间）、空列表、归属校验，以及
 * 「未接入」能力是否如实声明（审批通过不代表资源已自动发放），以及写入参数校验。
 */
@ExtendWith(MockitoExtension.class)
class ApplicationServiceTest {

    @Mock
    private ApplicationRepository repository;

    @Mock
    private IamRepository iamRepository;

    @InjectMocks
    private ApplicationService service;

    private final UUID studentId = UUID.randomUUID();

    private void stubStudent() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "stu01", null, null, null, null, "李同学", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.student));
    }

    private static ApplicationRecord record(ApplicationCategory category, ApplicationStatus status,
                                            OffsetDateTime createdAt) {
        return new ApplicationRecord(UUID.randomUUID(), "GPU 资源申请 (A100 x1)", category, status, createdAt);
    }

    @Test
    void studentApplications_mapsCategoryStatusAndCreatedAt() {
        stubStudent();
        when(repository.listForStudent(studentId)).thenReturn(List.of(
                record(ApplicationCategory.COMPUTE_RESOURCE, ApplicationStatus.PENDING,
                        OffsetDateTime.parse("2026-06-22T09:30:00+08:00")),
                record(ApplicationCategory.AI_TOOL, ApplicationStatus.REJECTED,
                        OffsetDateTime.parse("2026-06-15T14:00:00+08:00"))));

        StudentApplicationsResponse response = service.studentApplications(studentId);

        assertThat(response.studentId()).isEqualTo(studentId);
        assertThat(response.applications()).hasSize(2);

        ApplicationItemResponse first = response.applications().get(0);
        assertThat(first.title()).isEqualTo("GPU 资源申请 (A100 x1)");
        assertThat(first.category()).isEqualTo("COMPUTE_RESOURCE");
        assertThat(first.status()).isEqualTo("PENDING");
        assertThat(first.createdAt())
                .isEqualTo(OffsetDateTime.parse("2026-06-22T09:30:00+08:00"));

        assertThat(response.applications().get(1).category()).isEqualTo("AI_TOOL");
        assertThat(response.applications().get(1).status()).isEqualTo("REJECTED");
    }

    @Test
    void studentApplications_returnsEmptyListWhenNoApplication() {
        stubStudent();
        when(repository.listForStudent(studentId)).thenReturn(List.of());

        StudentApplicationsResponse response = service.studentApplications(studentId);

        assertThat(response.applications()).isEmpty();
    }

    @Test
    void studentApplications_declaresNotIntegratedCapabilities() {
        stubStudent();
        when(repository.listForStudent(studentId)).thenReturn(List.of());

        StudentApplicationsResponse response = service.studentApplications(studentId);

        assertThat(response.notIntegrated()).hasSize(3);
        assertThat(response.notIntegrated()).allSatisfy(item -> assertThat(item).contains("未接入"));
    }

    @Test
    void studentApplications_unknownUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service.studentApplications(studentId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentApplications_nonStudentUser_throwsNotFound() {
        when(iamRepository.findUserById(studentId)).thenReturn(Optional.of(new UserRecord(
                studentId, "t01", null, null, null, null, "张老师", null, null, null, null, null, "ACTIVE")));
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.teacher));

        assertThatThrownBy(() -> service.studentApplications(studentId))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("无法查看申请")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void studentApplications_nullStudentId_throwsBadRequest() {
        assertThatThrownBy(() -> service.studentApplications(null))
                .isInstanceOf(ApiException.class)
                .hasMessageContaining("缺少学生 ID")
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void createRejectsInvalidOrOversizedFields() {
        stubStudent();
        for (var request : List.of(
                new ApplicationCreateRequest(" ", "RESOURCE", "说明"),
                new ApplicationCreateRequest("a".repeat(201), "RESOURCE", "说明"),
                new ApplicationCreateRequest("标题", "OTHER", "说明"),
                new ApplicationCreateRequest("标题", null, "说明"),
                new ApplicationCreateRequest("标题", "RESOURCE", " "),
                new ApplicationCreateRequest("标题", "RESOURCE", "a".repeat(5001)))) {
            assertThatThrownBy(() -> service.create(studentId, request))
                    .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).status()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        org.mockito.Mockito.verifyNoInteractions(repository);
    }

    @Test
    void reviewRejectsPendingDecisionAndEmptyOrOversizedComment() {
        when(iamRepository.findRoles(studentId)).thenReturn(List.of(AuthRole.admin));
        for (var request : List.of(new ApplicationReviewRequest("PENDING", "说明"),
                new ApplicationReviewRequest("APPROVED", " "),
                new ApplicationReviewRequest("REJECTED", "a".repeat(2001)))) {
            assertThatThrownBy(() -> service.review(studentId, UUID.randomUUID(), request))
                    .isInstanceOf(ApiException.class).extracting(e -> ((ApiException) e).status()).isEqualTo(HttpStatus.BAD_REQUEST);
        }
        org.mockito.Mockito.verifyNoInteractions(repository);
    }
}
