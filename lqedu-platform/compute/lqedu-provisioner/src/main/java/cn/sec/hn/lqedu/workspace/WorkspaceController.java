package cn.sec.hn.lqedu.workspace;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.StreamingResponseBody;

import java.util.UUID;

@RestController
@RequestMapping("/api/workspaces")
public class WorkspaceController {
    private final WorkspaceService workspaceService;
    private final WorkspaceProxyService proxyService;

    public WorkspaceController(WorkspaceService workspaceService, WorkspaceProxyService proxyService) {
        this.workspaceService = workspaceService;
        this.proxyService = proxyService;
    }

    @PostMapping("/start")
    public WorkspaceSessionResponse startWorkspace(@RequestBody WorkspaceStartRequest request) {
        return workspaceService.startWorkspace(request);
    }

    /**
     * 幂等销毁：重复调用仍返回 204。
     */
    @DeleteMapping("/{sessionId}")
    public ResponseEntity<Void> destroyWorkspace(@PathVariable UUID sessionId) {
        workspaceService.destroyWorkspace(sessionId);
        return ResponseEntity.noContent().build();
    }

    /**
     * Jupyter HTTP 代理；WebSocket 升级由 WorkspaceWebSocketMapping 先行处理。
     */
    @RequestMapping("/{sessionId}/proxy/{tool}/**")
    public ResponseEntity<StreamingResponseBody> proxy(
            @PathVariable UUID sessionId,
            @PathVariable String tool,
            HttpServletRequest request
    ) {
        return proxyService.forward(sessionId, tool, request);
    }
}
