package cn.sec.hn.lqedu.workspace;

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

    public WorkspaceController(WorkspaceService workspaceService) {
        this.workspaceService = workspaceService;
    }

    @PostMapping("/start")
    public WorkspaceSessionResponse startWorkspace(@RequestBody WorkspaceStartRequest request) {
        return workspaceService.startWorkspace(request);
    }

    /** 工作区能力声明：容器平台未接入时 available=false，前端据此禁用启动并显式提示。 */
    @GetMapping("/capability")
    public WorkspaceCapabilityResponse capability() {
        return workspaceService.capability();
    }

    @PostMapping("/{sessionId}/stop")
    public WorkspaceStopResponse stopWorkspace(
            @PathVariable UUID sessionId,
            @RequestBody(required = false) WorkspaceStopRequest request) {
        return workspaceService.stopWorkspace(sessionId, request);
    }

    @GetMapping("/{sessionId}/proxy/{tool}/**")
    public ResponseEntity<Void> proxyPlaceholder(
            @PathVariable UUID sessionId,
            @PathVariable String tool,
            @RequestParam(required = false) UUID userId) {
        workspaceService.requireOwnedActiveSession(sessionId, userId);
        return ResponseEntity.status(503)
                .header("X-LQEDU-Workspace-Tool", tool)
                .header("X-LQEDU-Workspace-Status", "PROXY_NOT_ATTACHED")
                .build();
    }
}
