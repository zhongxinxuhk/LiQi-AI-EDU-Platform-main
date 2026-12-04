package cn.sec.hn.lqedu.scheduler.resource;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;

/**
 * 节点代理心跳与资源视图 API [TD-6.1 / TD-6.6]。
 */
@RestController
@RequestMapping("/api/scheduler")
public class ResourceViewController {

    private final ResourceViewService views;

    public ResourceViewController(ResourceViewService views) {
        this.views = views;
    }

    @PostMapping("/nodes/heartbeat")
    public NodeResourceView heartbeat(@RequestBody NodeHeartbeatRequest request) {
        return views.heartbeat(request);
    }

    @GetMapping("/resource-view")
    public List<NodeResourceView> list(
            @RequestParam(defaultValue = "false") boolean includeStale) {
        return views.list(includeStale);
    }

    @GetMapping("/resource-view/{nodeId}")
    public NodeResourceView get(@PathVariable String nodeId) {
        return views.get(nodeId);
    }
}
