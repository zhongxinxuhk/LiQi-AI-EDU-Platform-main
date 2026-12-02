package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;
import cn.sec.hn.lqedu.common.dto.IdentityResponse;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class ExternalIdentityLoginServiceTest {

    @Test
    void writesOrganizationAndIdpDimensionsAndDoesNotWriteLegacyFeishuTable() {
        IamRepository repository = mock(IamRepository.class);
        IamService iamService = mock(IamService.class);
        ExternalIdentityLoginService service = new ExternalIdentityLoginService(repository, iamService);

        UUID organizationId = UUID.randomUUID();
        UUID idpId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        UUID externalIdentityId = UUID.randomUUID();
        IdpContext idp = new IdpContext(
                organizationId, "hnu", "湖南大学", idpId, "console-idp",
                "飞书主应用", "FEISHU", "REDIRECT", null, "cli_hnu", "secret",
                Map.of("tenantKey", "tenant-hnu"));
        AuthenticatedIdentity identity = new AuthenticatedIdentity(
                "feishu", "open-1", "user-1", "open-1", "union-1", "tenant-hnu", "E001",
                "E001", "张三", null, null, null, "student@hnu.edu.cn", "信息学院",
                "user-1", "湖南大学", "信息学院", "学生", AuthRole.student, "飞书",
                Map.of("open_id", "open-1"));
        UserRecord user = new UserRecord(
                userId, "hnu_e001", null, null, null, null,
                "张三", null, null, null, "student@hnu.edu.cn", "信息学院", "ACTIVE");
        IdentityResponse response = new IdentityResponse(
                userId, "hnu_e001", List.of(AuthRole.student), List.of(), null,
                "ACTIVE", false, false);

        when(repository.findUserByExternalIdentity(organizationId, idpId, "open-1"))
                .thenReturn(Optional.of(user));
        when(repository.updateUserProfile(any(), any(), any(), any(), any(), any(), any()))
                .thenReturn(user);
        when(repository.upsertExternalIdentity(any(), any(), any(), any(), any(), any(),
                any(), any(), any(), any(), any(), any())).thenReturn(externalIdentityId);
        when(iamService.toIdentity(user)).thenReturn(response);

        assertThat(service.login(idp, identity)).isSameAs(response);

        verify(repository).ensureUserOrg(userId, organizationId, "E001");
        verify(repository).ensureUserOrgRole(userId, organizationId, AuthRole.student);
        verify(repository).upsertExternalIdentity(
                eq(userId), eq(organizationId), eq(idpId), eq("feishu"), eq("open-1"),
                eq("user-1"), eq("open-1"), eq("union-1"), eq("tenant-hnu"), eq("E001"),
                eq("飞书"), any());
        verify(repository, never()).upsertFeishuIdentity(
                any(), any(), any(), any(), any(), any(), any());
    }
}