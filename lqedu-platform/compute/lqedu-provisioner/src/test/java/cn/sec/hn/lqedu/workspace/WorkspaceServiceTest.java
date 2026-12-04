package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.iam.UserRecord;
import cn.sec.hn.lqedu.provider.ComputeProvider;
import cn.sec.hn.lqedu.provider.Endpoint;
import cn.sec.hn.lqedu.provider.InstanceRef;
import cn.sec.hn.lqedu.provider.LaunchResult;
import cn.sec.hn.lqedu.provider.LaunchSpec;
import cn.sec.hn.lqedu.provider.ProviderException;
import cn.sec.hn.lqedu.provider.ProviderType;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.mockito.ArgumentCaptor;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertThrows;
import static org.junit.jupiter.api.Assertions.assertTrue;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.ArgumentMatchers.eq;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkspaceServiceTest {

    private WorkspaceRepository workspaceRepository;
    private WorkspaceRuntimeRepository runtimeRepository;
    private IamRepository iamRepository;
    private ComputeProvider computeProvider;
    private WorkspaceService service;

    private final UUID userId = UUID.randomUUID();
    private final UUID sessionId = UUID.randomUUID();
    private final OffsetDateTime expiresAt = OffsetDateTime.now().plusHours(4);

    @BeforeEach
    void setUp() {
        workspaceRepository = mock(WorkspaceRepository.class);
        runtimeRepository = mock(WorkspaceRuntimeRepository.class);
        iamRepository = mock(IamRepository.class);
        computeProvider = mock(ComputeProvider.class);
        service = new WorkspaceService(
                workspaceRepository,
                runtimeRepository,
                iamRepository,
                computeProvider,
                Duration.ofHours(4),
                "jupyter/base-notebook:latest",
                true,
                2,
                4096
        );
        when(iamRepository.findUserById(userId)).thenReturn(Optional.of(mock(UserRecord.class)));
        when(workspaceRepository.upsertSession(eq(userId), eq("lab-jupyter-01"), any()))
                .thenReturn(starting());
        when(workspaceRepository.markRunning(sessionId)).thenReturn(running());
        when(computeProvider.type()).thenReturn(ProviderType.DOCKER);
        when(computeProvider.launch(any())).thenReturn(new LaunchResult("container-1", "docker-local", "docker-local"));
        when(computeProvider.expose(any()))
                .thenReturn(new Endpoint("http", "127.0.0.1", 49153, ""));
    }

    @Test
    @DisplayName("启动：拉起容器并记录运行态与 Jupyter 代理路径")
    void startsRealWorkspace() {
        WorkspaceSessionResponse response = service.startWorkspace(
                new WorkspaceStartRequest(userId, "lab-jupyter-01", "jupyter")
        );

        assertEquals(sessionId, response.sessionId());
        assertEquals("RUNNING", response.status());
        assertEquals(1, response.tools().size());
        assertTrue(response.tools().get(0).src().endsWith("/jupyter/lab"));
        assertTrue(response.tools().get(0).healthcheckUrl().endsWith("/jupyter/api/status"));

        ArgumentCaptor<LaunchSpec> spec = ArgumentCaptor.forClass(LaunchSpec.class);
        verify(computeProvider).launch(spec.capture());
        assertEquals(sessionId, spec.getValue().attemptId());
        assertEquals("jupyter/base-notebook:latest", spec.getValue().image());
        assertEquals("/api/workspaces/" + sessionId + "/proxy/jupyter", spec.getValue().basePath());

        verify(runtimeRepository).saveRunning(
                eq(sessionId), eq("DOCKER"), eq("container-1"),
                eq("127.0.0.1"), eq(49153),
                eq("/api/workspaces/" + sessionId + "/proxy/jupyter"),
                eq(expiresAt)
        );
        verify(workspaceRepository).markRunning(sessionId);
    }

    @Test
    @DisplayName("启动失败：落 FAILED 并返回 503")
    void marksFailedWhenProviderFails() {
        when(computeProvider.launch(any())).thenThrow(new ProviderException("镜像未预热"));

        ApiException error = assertThrows(ApiException.class, () -> service.startWorkspace(
                new WorkspaceStartRequest(userId, "lab-jupyter-01", "jupyter")
        ));

        assertEquals(503, error.status().value());
        assertTrue(error.getMessage().contains("镜像未预热"));
        verify(runtimeRepository).saveFailed(
                eq(sessionId), eq("DOCKER"),
                eq("/api/workspaces/" + sessionId + "/proxy/jupyter"),
                eq(expiresAt), eq("镜像未预热")
        );
        verify(workspaceRepository).markFailed(sessionId);
    }

    @Test
    @DisplayName("销毁：即使没有运行态记录也按 attemptId 幂等清理")
    void destroysWithoutRuntimeRecord() {
        when(runtimeRepository.find(sessionId)).thenReturn(Optional.empty());

        service.destroyWorkspace(sessionId);

        verify(computeProvider).destroy(eq(new InstanceRef("DOCKER", null, sessionId)));
        verify(runtimeRepository).markStopped(sessionId);
        verify(workspaceRepository).markStopped(sessionId);
    }

    private WorkspaceSessionRecord starting() {
        return new WorkspaceSessionRecord(
                sessionId, userId, "lab-jupyter-01", "STARTING",
                "/api/workspaces/" + sessionId + "/proxy", expiresAt
        );
    }

    private WorkspaceSessionRecord running() {
        return new WorkspaceSessionRecord(
                sessionId, userId, "lab-jupyter-01", "RUNNING",
                "/api/workspaces/" + sessionId + "/proxy", expiresAt
        );
    }
}
