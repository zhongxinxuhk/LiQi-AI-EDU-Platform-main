package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.iam.IamRepository;
import cn.sec.hn.lqedu.provider.ComputeProvider;
import cn.sec.hn.lqedu.provider.Endpoint;
import cn.sec.hn.lqedu.provider.InstanceRef;
import cn.sec.hn.lqedu.provider.LaunchResult;
import cn.sec.hn.lqedu.provider.LaunchSpec;
import cn.sec.hn.lqedu.provider.ProviderException;
import cn.sec.hn.lqedu.provider.ProviderType;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class WorkspaceService {
    private final WorkspaceRepository workspaceRepository;
    private final WorkspaceRuntimeRepository runtimeRepository;
    private final IamRepository iamRepository;
    private final ComputeProvider computeProvider;
    private final Duration sessionTtl;
    private final String workspaceImage;
    private final boolean enabled;
    private final int cpuCores;
    private final int memoryMb;

    public WorkspaceService(
            WorkspaceRepository workspaceRepository,
            WorkspaceRuntimeRepository runtimeRepository,
            IamRepository iamRepository,
            ComputeProvider computeProvider,
            @Value("${lqedu.workspace.session-ttl:PT4H}") Duration sessionTtl,
            @Value("${lqedu.provisioner.image:jupyter/base-notebook:latest}") String workspaceImage,
            @Value("${lqedu.provisioner.enabled:true}") boolean enabled,
            @Value("${lqedu.provisioner.cpu-cores:2}") int cpuCores,
            @Value("${lqedu.provisioner.memory-mb:4096}") int memoryMb
    ) {
        this.workspaceRepository = workspaceRepository;
        this.runtimeRepository = runtimeRepository;
        this.iamRepository = iamRepository;
        this.computeProvider = computeProvider;
        this.sessionTtl = sessionTtl;
        this.workspaceImage = workspaceImage;
        this.enabled = enabled;
        this.cpuCores = cpuCores;
        this.memoryMb = memoryMb;
    }

    public WorkspaceSessionResponse startWorkspace(WorkspaceStartRequest request) {
        if (!enabled) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "环境供给器未启用。");
        }
        UUID userId = requireUserId(request.userId());
        String labId = requireText(request.labId(), "实验编号不能为空。");

        iamRepository.findUserById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));

        WorkspaceSessionRecord session = workspaceRepository.upsertSession(
                userId,
                labId,
                OffsetDateTime.now().plus(sessionTtl)
        );
        String basePath = session.proxyBasePath() + "/jupyter";

        try {
            LaunchResult launched = computeProvider.launch(new LaunchSpec(
                    session.id(),
                    session.id(),
                    userId,
                    labId,
                    workspaceImage,
                    basePath
            ));
            Endpoint endpoint = computeProvider.expose(new InstanceRef(
                    computeProvider.type().name(),
                    launched.instanceId(),
                    session.id()
            ));
            runtimeRepository.saveRunning(
                    session.id(),
                    computeProvider.type().name(),
                    launched.instanceId(),
                    endpoint.host(),
                    endpoint.port(),
                    basePath,
                    session.expiresAt()
            );
            session = workspaceRepository.markRunning(session.id());
            return toResponse(session);
        } catch (RuntimeException error) {
            String reason = safeMessage(error);
            runtimeRepository.saveFailed(
                    session.id(),
                    computeProvider.type().name(),
                    basePath,
                    session.expiresAt(),
                    reason
            );
            workspaceRepository.markFailed(session.id());
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "实验工作区启动失败：" + reason);
        }
    }

    public WorkspaceSessionRecord requireActiveSession(UUID sessionId) {
        return workspaceRepository.findActiveSession(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验工作区不存在或已过期。"));
    }

    public WorkspaceRuntime requireRuntime(UUID sessionId) {
        requireActiveSession(sessionId);
        WorkspaceRuntime runtime = runtimeRepository.find(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验工作区尚未分配运行实例。"));
        if (!"RUNNING".equals(runtime.status())) {
            throw new ApiException(HttpStatus.NOT_FOUND, "实验工作区当前不可代理。");
        }
        return runtime;
    }

    /**
     * 幂等销毁：会话不存在、实例已删除时同样成功返回。
     */
    public void destroyWorkspace(UUID sessionId) {
        WorkspaceRuntime runtime = runtimeRepository.find(sessionId).orElse(null);
        String providerName = runtime == null ? ProviderType.DOCKER.name() : runtime.provider();
        try {
            computeProvider.destroy(new InstanceRef(
                    providerName,
                    runtime == null ? null : runtime.instanceId(),
                    sessionId
            ));
        } catch (ProviderException error) {
            if (runtime != null) {
                runtimeRepository.markFailed(sessionId, safeMessage(error));
            }
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "实验工作区销毁失败：" + safeMessage(error));
        }
        runtimeRepository.markStopped(sessionId);
        workspaceRepository.markStopped(sessionId);
    }

    private WorkspaceSessionResponse toResponse(WorkspaceSessionRecord session) {
        String base = session.proxyBasePath();
        List<WorkspaceToolResponse> tools = List.of(
                new WorkspaceToolResponse(
                        "jupyter",
                        "Notebook 编程",
                        "JupyterLab",
                        base + "/jupyter/lab",
                        base + "/jupyter/api/status",
                        30000,
                        "Jupyter 已就绪",
                        "success",
                        List.of(
                                new WorkspaceResourceResponse("CPU", cpuCores + " vCPU", "default"),
                                new WorkspaceResourceResponse("MEM", Math.max(1, memoryMb / 1024) + " GB", "default")
                        )
                )
        );
        return new WorkspaceSessionResponse(
                session.id(),
                session.userId(),
                session.labId(),
                session.status(),
                session.expiresAt(),
                tools
        );
    }

    private static UUID requireUserId(UUID userId) {
        if (userId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户编号不能为空。");
        }
        return userId;
    }

    private static String requireText(String value, String message) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return value.trim();
    }

    private static String safeMessage(RuntimeException error) {
        String message = error.getMessage();
        return message == null || message.isBlank() ? error.getClass().getSimpleName() : message;
    }
}
