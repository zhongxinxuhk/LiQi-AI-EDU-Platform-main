package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.provider.ComputeProvider;
import cn.sec.hn.lqedu.provider.InstanceRef;
import cn.sec.hn.lqedu.provider.ProviderException;
import org.junit.jupiter.api.BeforeEach;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.mockito.ArgumentMatchers.any;
import static org.mockito.Mockito.doThrow;
import static org.mockito.Mockito.mock;
import static org.mockito.Mockito.verify;
import static org.mockito.Mockito.when;

class WorkspaceReaperTest {

    private WorkspaceRuntimeRepository runtimeRepository;
    private WorkspaceRepository workspaceRepository;
    private ComputeProvider computeProvider;
    private WorkspaceReaper reaper;

    @BeforeEach
    void setUp() {
        runtimeRepository = mock(WorkspaceRuntimeRepository.class);
        workspaceRepository = mock(WorkspaceRepository.class);
        computeProvider = mock(ComputeProvider.class);
        reaper = new WorkspaceReaper(runtimeRepository, workspaceRepository, computeProvider);
    }

    @Test
    @DisplayName("TTL 到期：销毁容器并把会话置为 STOPPED")
    void destroysExpiredRuntime() {
        WorkspaceRuntime runtime = runtime();
        when(runtimeRepository.findExpired(50)).thenReturn(List.of(runtime));

        assertEquals(1, reaper.reapExpired());

        verify(computeProvider).destroy(new InstanceRef("DOCKER", "container-1", runtime.sessionId()));
        verify(runtimeRepository).markStopped(runtime.sessionId());
        verify(workspaceRepository).markStopped(runtime.sessionId());
    }

    @Test
    @DisplayName("TTL 销毁失败：保留 FAILED 记录等待下一轮")
    void keepsRuntimeWhenDestroyFails() {
        WorkspaceRuntime runtime = runtime();
        when(runtimeRepository.findExpired(50)).thenReturn(List.of(runtime));
        doThrow(new ProviderException("docker daemon unavailable"))
                .when(computeProvider).destroy(any());

        assertEquals(0, reaper.reapExpired());

        verify(runtimeRepository).markFailed(runtime.sessionId(), "docker daemon unavailable");
    }

    private WorkspaceRuntime runtime() {
        return new WorkspaceRuntime(
                UUID.randomUUID(),
                "DOCKER",
                "container-1",
                "127.0.0.1",
                49153,
                "/api/workspaces/session/proxy/jupyter",
                "RUNNING",
                null,
                OffsetDateTime.now().minusMinutes(1)
        );
    }
}
