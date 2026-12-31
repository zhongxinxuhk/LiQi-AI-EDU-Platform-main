package cn.sec.hn.lqedu.nodeagent;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 节点代理执行与资源观测 API [TD-4.1 / TD-6.4 / P6]。
 */
@RestController
@RequestMapping("/api/agent")
public class NodeAgentController {

    private final NodeResourceSampler sampler;
    private final NodeHeartbeatClient heartbeatClient;
    private final NodeWorkloadManager workloads;

    public NodeAgentController(NodeResourceSampler sampler,
                               NodeHeartbeatClient heartbeatClient,
                               NodeWorkloadManager workloads) {
        this.sampler = sampler;
        this.heartbeatClient = heartbeatClient;
        this.workloads = workloads;
    }

    @GetMapping("/resources")
    public NodeHeartbeatRequest resources() {
        return sampler.sample();
    }

    @PostMapping("/heartbeat")
    public Map<String, Object> triggerHeartbeat() {
        boolean ok = heartbeatClient.sendHeartbeatNow();
        return Map.of("ok", ok, "nodeId", sampler.sample().nodeId());
    }

    @GetMapping("/workloads")
    public List<NodeWorkloadManager.WorkloadRecord> listWorkloads() {
        return workloads.list();
    }

    @PostMapping("/workloads/launch")
    @ResponseStatus(HttpStatus.CREATED)
    public NodeWorkloadManager.WorkloadRecord launch(@RequestBody NodeWorkloadManager.LaunchCommand command) {
        return workloads.launch(command);
    }

    @GetMapping("/workloads/{attemptId}")
    public NodeWorkloadManager.WorkloadRecord getWorkload(@PathVariable UUID attemptId) {
        return workloads.get(attemptId);
    }

    @GetMapping("/workloads/{attemptId}/logs")
    public Map<String, Object> logs(@PathVariable UUID attemptId,
                                    @RequestParam(defaultValue = "50") int tail) {
        workloads.get(attemptId);
        return Map.of("attemptId", attemptId, "lines", workloads.logs(attemptId, tail));
    }

    @DeleteMapping("/workloads/{attemptId}")
    public Map<String, Object> destroy(@PathVariable UUID attemptId) {
        return workloads.destroy(attemptId);
    }

    @PostMapping("/reconcile")
    public Map<String, Object> reconcile() {
        int adopted = workloads.reconcileRunningContainers();
        return Map.of("adopted", adopted, "totalTracked", workloads.list().size());
    }
}
