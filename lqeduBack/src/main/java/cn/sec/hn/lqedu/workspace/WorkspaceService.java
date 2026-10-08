package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Duration;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class WorkspaceService {
    /** 代理基路径唯一合法形态：服务端按会话 UUID 生成（/api/workspaces/{uuid}/proxy），不含任何外部输入。 */
    private static final Pattern PROXY_BASE_PATH_PATTERN = Pattern.compile(
            "^/api/workspaces/[0-9a-f]{8}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}/proxy$");

    private final WorkspaceRepository workspaceRepository;
    private final IamRepository iamRepository;
    private final Duration sessionTtl;
    private final String provisioner;

    public WorkspaceService(
            WorkspaceRepository workspaceRepository,
            IamRepository iamRepository,
            @Value("${lqedu.workspace.session-ttl:PT4H}") Duration sessionTtl,
            @Value("${lqedu.workspace.provisioner:none}") String provisioner
    ) {
        this.workspaceRepository = workspaceRepository;
        this.iamRepository = iamRepository;
        this.sessionTtl = sessionTtl;
        this.provisioner = provisioner;
    }

    /**
     * 实验工作区能力声明。
     *
     * <p>容器平台（Docker / K8s provisioner）尚未接入：{@code lqedu.workspace.provisioner}
     * 默认 {@code none}，此时不允许创建「看似可用」的会话 —— 前端据 {@code available=false}
     * 禁用启动并显式提示，不以假环境冒充真实环境。
     * {@code stub} 仅限测试/联调（会话落库、不拉起真实容器），生产不得开启；
     * 其余未识别取值一律按未接入处理（防止配置笔误把假环境放出去）。
     */
    public WorkspaceCapabilityResponse capability() {
        boolean available = provisionerAttached();
        return new WorkspaceCapabilityResponse(
                available,
                provisioner,
                available ? null : "实验环境未部署（容器平台尚未接入），暂无法启动实验工作区。");
    }

    private boolean provisionerAttached() {
        String value = provisioner == null ? "none" : provisioner.trim().toLowerCase(Locale.ROOT);
        return "stub".equals(value);
    }

    @Transactional
    public WorkspaceSessionResponse startWorkspace(WorkspaceStartRequest request) {
        if (!provisionerAttached()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE,
                    "实验环境未部署（容器平台尚未接入），暂无法启动实验工作区。");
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

        // 当前阶段先签发稳定会话和动态代理 URL；后续 Docker provisioner 接在这里。
        session = workspaceRepository.markRunning(session.id());
        return toResponse(session);
    }

    public WorkspaceSessionRecord requireActiveSession(UUID sessionId) {
        return workspaceRepository.findActiveSession(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验工作区不存在或已过期。"));
    }

    /** 校验会话归属：BFF 只用服务端会话身份填充 userId，前端无法指定他人。 */
    public WorkspaceSessionRecord requireOwnedActiveSession(UUID sessionId, UUID userId) {
        requireUserId(userId);
        WorkspaceSessionRecord session = requireActiveSession(sessionId);
        if (!session.userId().equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "无权访问他人的实验工作区。");
        }
        return session;
    }

    @Transactional
    public WorkspaceStopResponse stopWorkspace(UUID sessionId, WorkspaceStopRequest request) {
        UUID userId = requireUserId(request == null ? null : request.userId());
        WorkspaceSessionRecord session = workspaceRepository.findById(sessionId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "实验工作区不存在。"));
        if (!session.userId().equals(userId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "只能停止本人的实验工作区。");
        }
        if (!"STOPPED".equals(session.status())) {
            session = workspaceRepository.markStopped(sessionId);
        }
        return new WorkspaceStopResponse(true, session.id(), session.status());
    }

    private WorkspaceSessionResponse toResponse(WorkspaceSessionRecord session) {
        String base = requireSafeProxyBasePath(session.proxyBasePath());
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

    /**
     * 下发前端前复核代理基路径：该值本应完全由服务端生成；一旦出现越界形态
     * （历史脏数据 / 人工篡改）即拒绝返回，避免被拼进 iframe / fetch 地址。
     */
    private static String requireSafeProxyBasePath(String base) {
        if (base == null || !PROXY_BASE_PATH_PATTERN.matcher(base).matches()) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "工作区代理路径异常，已拒绝返回。");
        }
        return base;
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
