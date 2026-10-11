package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.auth.ActorUserId;
import cn.sec.hn.lqedu.auth.AuthorizationService;
import cn.sec.hn.lqedu.auth.RequireAuthenticated;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces")
public class WorkspaceController {
    private final WorkspaceService workspaceService;
    private final AuthorizationService authorizationService;

    public WorkspaceController(WorkspaceService workspaceService, AuthorizationService authorizationService) {
        this.workspaceService = workspaceService;
        this.authorizationService = authorizationService;
    }

    @PostMapping("/start")
    @RequireAuthenticated
    public WorkspaceSessionResponse startWorkspace(
            @RequestBody WorkspaceStartRequest request,
            @ActorUserId UUID actorUserId
    ) {
        // 入参 userId 必须与登录身份一致；actor 缺失（legacy / 过渡直连）沿用入参（子束 4 删除回退）。
        UUID userId = authorizationService.bindActorIdentity(actorUserId, request.userId());
        return workspaceService.startWorkspace(new WorkspaceStartRequest(userId, request.labId(), request.workbenchType()));
    }

    /** 工作区能力声明：容器平台未接入时 available=false，前端据此禁用启动并显式提示。 */
    @GetMapping("/capability")
    @RequireAuthenticated
    public WorkspaceCapabilityResponse capability() {
        return workspaceService.capability();
    }

    @PostMapping("/{sessionId}/stop")
    @RequireAuthenticated
    public WorkspaceStopResponse stopWorkspace(
            @PathVariable UUID sessionId,
            @RequestBody(required = false) WorkspaceStopRequest request,
            @ActorUserId UUID actorUserId
    ) {
        UUID requestedUserId = request == null ? null : request.userId();
        UUID userId = authorizationService.bindActorIdentity(actorUserId, requestedUserId);
        return workspaceService.stopWorkspace(sessionId, new WorkspaceStopRequest(userId));
    }

    @GetMapping("/{sessionId}/proxy/{tool}/**")
    @RequireAuthenticated
    public ResponseEntity<Void> proxyPlaceholder(
            @PathVariable UUID sessionId,
            @PathVariable String tool,
            @RequestParam(required = false) UUID userId,
            @ActorUserId UUID actorUserId
    ) {
        UUID effectiveUserId = authorizationService.bindActorIdentity(actorUserId, userId);
        workspaceService.requireOwnedActiveSession(sessionId, effectiveUserId);
        return ResponseEntity.status(503)
                .header("X-LQEDU-Workspace-Tool", tool)
                .header("X-LQEDU-Workspace-Status", "PROXY_NOT_ATTACHED")
                .build();
    }
}
