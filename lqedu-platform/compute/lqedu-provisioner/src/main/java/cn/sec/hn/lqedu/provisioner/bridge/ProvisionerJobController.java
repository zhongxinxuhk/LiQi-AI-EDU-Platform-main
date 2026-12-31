package cn.sec.hn.lqedu.provisioner.bridge;

import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 供给器作业桥接与重放控制 API（供 Demo 演示、运维排障与 ACR-27 恢复调用）。
 */
@RestController
@RequestMapping("/api/provisioner/jobs")
public class ProvisionerJobController {

    private final JobProvisioningBridge bridge;

    public ProvisionerJobController(JobProvisioningBridge bridge) {
        this.bridge = bridge;
    }

    @GetMapping
    public List<JobAttemptRepository.JobAttempt> list(@RequestParam(defaultValue = "50") int limit) {
        return bridge.listAttempts(limit);
    }

    @GetMapping("/{jobId}")
    public JobAttemptRepository.JobAttempt get(@PathVariable UUID jobId) {
        return bridge.getAttempt(jobId);
    }

    @PostMapping("/poll")
    public ResponseEntity<JobAttemptRepository.JobAttempt> pollOnce() {
        return bridge.pollAndProvisionOnce()
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @PostMapping("/reconcile")
    public Map<String, Object> reconcile() {
        List<JobAttemptRepository.JobAttempt> replayed = bridge.reconcilePendingAttempts();
        return Map.of("replayedCount", replayed.size(), "attempts", replayed);
    }

    @DeleteMapping("/{jobId}")
    public ResponseEntity<Void> destroy(@PathVariable UUID jobId) {
        bridge.destroyJob(jobId);
        return ResponseEntity.noContent().build();
    }
}
