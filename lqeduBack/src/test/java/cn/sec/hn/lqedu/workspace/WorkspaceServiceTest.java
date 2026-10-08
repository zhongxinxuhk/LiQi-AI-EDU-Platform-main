package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.iam.UserRecord;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;
import org.springframework.http.HttpStatus;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.never;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.verifyNoInteractions;
import static org.mockito.Mockito.when;

/**
 * 工作区能力的单元测试（第 6 期）。
 *
 * <p>核心契约：容器平台未接入时（{@code lqedu.workspace.provisioner=none}，生产默认）
 * <b>不得</b>创建「看似可用」的会话；停止与代理必须校验会话归属。
 */
@ExtendWith(MockitoExtension.class)
class WorkspaceServiceTest {

    @Mock
    private WorkspaceRepository workspaceRepository;

    @Mock
    private IamRepository iamRepository;

    private final UUID userId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();

    private WorkspaceService service(String provisioner) {
        return new WorkspaceService(workspaceRepository, iamRepository, Duration.ofHours(4), provisioner);
    }

    private WorkspaceSessionRecord session(UUID owner, String status) {
        return new WorkspaceSessionRecord(sessionId, owner, "lab-1", status,
                "/api/workspaces/" + sessionId + "/proxy", OffsetDateTime.now().plusHours(4));
    }

    private UserRecord user() {
        return new UserRecord(userId, "stu-1", null, null, null, null, "测试学生", null,
                null, null, null, null, "ACTIVE");
    }

    @Test
    void capability_defaultProvisioner_isUnavailable() {
        WorkspaceCapabilityResponse capability = service("none").capability();

        assertThat(capability.available()).isFalse();
        assertThat(capability.provisioner()).isEqualTo("none");
        assertThat(capability.message()).contains("未部署");
    }

    @Test
    void capability_unknownProvisioner_treatedAsUnavailable() {
        WorkspaceCapabilityResponse capability = service("k8s-typo").capability();

        assertThat(capability.available()).isFalse();
    }

    @Test
    void startWorkspace_withoutProvisioner_throwsServiceUnavailable() {
        WorkspaceStartRequest request = new WorkspaceStartRequest(userId, "lab-1", "jupyter");

        assertThatThrownBy(() -> service("none").startWorkspace(request))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.SERVICE_UNAVAILABLE);
        verifyNoInteractions(workspaceRepository);
    }

    @Test
    void startWorkspace_stubProvisioner_createsRunningSession() {
        when(iamRepository.findUserById(userId)).thenReturn(Optional.of(user()));
        when(workspaceRepository.upsertSession(eq(userId), eq("lab-1"), any()))
                .thenReturn(session(userId, "STARTING"));
        when(workspaceRepository.markRunning(sessionId)).thenReturn(session(userId, "RUNNING"));

        WorkspaceSessionResponse response = service("stub").startWorkspace(
                new WorkspaceStartRequest(userId, "lab-1", "jupyter"));

        assertThat(response.status()).isEqualTo("RUNNING");
        assertThat(response.tools()).isNotEmpty();
    }

    @Test
    void startWorkspace_tamperedProxyBasePath_throwsInternalServerError() {
        when(iamRepository.findUserById(userId)).thenReturn(Optional.of(user()));
        when(workspaceRepository.upsertSession(eq(userId), eq("lab-1"), any()))
                .thenReturn(session(userId, "STARTING"));
        when(workspaceRepository.markRunning(sessionId)).thenReturn(new WorkspaceSessionRecord(
                sessionId, userId, "lab-1", "RUNNING",
                "//evil.example.com/steal", OffsetDateTime.now().plusHours(4)));

        assertThatThrownBy(() -> service("stub").startWorkspace(
                new WorkspaceStartRequest(userId, "lab-1", "jupyter")))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.INTERNAL_SERVER_ERROR);
    }

    @Test
    void stopWorkspace_missingSession_throwsNotFound() {
        when(workspaceRepository.findById(sessionId)).thenReturn(Optional.empty());

        assertThatThrownBy(() -> service("none").stopWorkspace(sessionId, new WorkspaceStopRequest(userId)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.NOT_FOUND);
    }

    @Test
    void stopWorkspace_foreignSession_throwsForbidden() {
        when(workspaceRepository.findById(sessionId))
                .thenReturn(Optional.of(session(UUID.randomUUID(), "RUNNING")));

        assertThatThrownBy(() -> service("none").stopWorkspace(sessionId, new WorkspaceStopRequest(userId)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
        verify(workspaceRepository, never()).markStopped(any());
    }

    @Test
    void stopWorkspace_marksStopped() {
        when(workspaceRepository.findById(sessionId)).thenReturn(Optional.of(session(userId, "RUNNING")));
        when(workspaceRepository.markStopped(sessionId)).thenReturn(session(userId, "STOPPED"));

        WorkspaceStopResponse response = service("none").stopWorkspace(sessionId, new WorkspaceStopRequest(userId));

        assertThat(response.ok()).isTrue();
        assertThat(response.sessionId()).isEqualTo(sessionId);
        assertThat(response.status()).isEqualTo("STOPPED");
    }

    @Test
    void stopWorkspace_alreadyStopped_isIdempotent() {
        when(workspaceRepository.findById(sessionId)).thenReturn(Optional.of(session(userId, "STOPPED")));

        WorkspaceStopResponse response = service("none").stopWorkspace(sessionId, new WorkspaceStopRequest(userId));

        assertThat(response.status()).isEqualTo("STOPPED");
        verify(workspaceRepository, never()).markStopped(any());
    }

    @Test
    void stopWorkspace_missingUserId_throwsBadRequest() {
        assertThatThrownBy(() -> service("none").stopWorkspace(sessionId, new WorkspaceStopRequest(null)))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }

    @Test
    void requireOwnedActiveSession_foreignOwner_throwsForbidden() {
        when(workspaceRepository.findActiveSession(sessionId))
                .thenReturn(Optional.of(session(UUID.randomUUID(), "RUNNING")));

        assertThatThrownBy(() -> service("none").requireOwnedActiveSession(sessionId, userId))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.FORBIDDEN);
    }

    @Test
    void requireOwnedActiveSession_ownerPasses() {
        WorkspaceSessionRecord record = session(userId, "RUNNING");
        when(workspaceRepository.findActiveSession(sessionId)).thenReturn(Optional.of(record));

        assertThat(service("none").requireOwnedActiveSession(sessionId, userId)).isEqualTo(record);
    }

    @Test
    void requireOwnedActiveSession_missingUserId_throwsBadRequest() {
        assertThatThrownBy(() -> service("none").requireOwnedActiveSession(sessionId, null))
                .isInstanceOf(ApiException.class)
                .extracting(e -> ((ApiException) e).status())
                .isEqualTo(HttpStatus.BAD_REQUEST);
    }
}
