package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

@Service
public class WorkspaceService {
    private final WorkspaceRepository workspaceRepository;
    private final IamRepository iamRepository;
    private final Duration sessionTtl;

    public WorkspaceService(
            WorkspaceRepository workspaceRepository,
            IamRepository iamRepository,
            @Value("${lqedu.workspace.session-ttl:PT4H}") Duration sessionTtl
    ) {
        this.workspaceRepository = workspaceRepository;
        this.iamRepository = iamRepository;
        this.sessionTtl = sessionTtl;
    }

    @Transactional
    public WorkspaceSessionResponse startWorkspace(WorkspaceStartRequest request) {
        UUID userId = requireUserId(request.userId());
        String labId = requireText(request.labId(), "实验编号不能为空。");

        iamRepository.findUserById(userId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "用户不存在。"));

        WorkspaceSessionRecord session = workspaceRepository.upsertSession(
                userId,
                labId,
                OffsetDateTime.now().plus(sessionTtl)
        );

        // 当前阶段先签发稳定会话和动态代理 URL；后续 Docker provisioner 接在这里。
        session = workspaceRepository.markRunning(session.id());
        return toResponse(session);
    }

    public WorkspaceSessionRecord requireActiveSession(UUID sessionId) {
        return workspaceRepository.findActiveSession(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验工作区不存在或已过期。"));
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
                        "容器已分配",
                        "processing",
                        List.of(
                                new WorkspaceResourceResponse("CPU", "2 vCPU", "default"),
                                new WorkspaceResourceResponse("MEM", "4 GB", "default")
                        )
                ),
                new WorkspaceToolResponse(
                        "mlflow",
                        "实验跟踪",
                        "MLflow",
                        base + "/mlflow/",
                        base + "/mlflow/health",
                        20000,
                        "Tracking 就绪",
                        "success",
                        List.of(
                                new WorkspaceResourceResponse("RUNS", "0", "default"),
                                new WorkspaceResourceResponse("MODEL", "N/A", "default")
                        )
                ),
                new WorkspaceToolResponse(
                        "tensorboard",
                        "训练可视化",
                        "TensorBoard",
                        base + "/tensorboard/",
                        base + "/tensorboard/",
                        20000,
                        "训练日志同步中",
                        "warning",
                        List.of(
                                new WorkspaceResourceResponse("GPU", "N/A", "warning"),
                                new WorkspaceResourceResponse("STEP", "0", "default")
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
}
