package cn.sec.hn.lqedu.workspace;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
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

    @GetMapping("/{sessionId}/proxy/{tool}/**")
    public ResponseEntity<Void> proxyPlaceholder(@PathVariable UUID sessionId, @PathVariable String tool) {
        workspaceService.requireActiveSession(sessionId);
        return ResponseEntity.status(503)
                .header("X-LQEDU-Workspace-Tool", tool)
                .header("X-LQEDU-Workspace-Status", "PROXY_NOT_ATTACHED")
                .build();
    }
}
