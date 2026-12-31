package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.scheduler.placement.PlacementDecisionView;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.net.URI;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 调度器作业受理与 DB 队列 API [TD-6.5]。
 */
@RestController
@RequestMapping("/api/scheduler")
public class SchedulerJobController {

    private final JobQueueService queue;

    public SchedulerJobController(JobQueueService queue) {
        this.queue = queue;
    }

    @PostMapping("/jobs")
    public ResponseEntity<SchedJob> submit(
            @RequestBody JobSubmitRequest request,
            @RequestHeader(name = "X-LQEdu-Org-Id", required = false) UUID organizationId) {
        SchedJob job = queue.submit(request, organizationId);
        return ResponseEntity.accepted()
                .location(URI.create("/api/scheduler/jobs/" + job.id()))
                .body(job);
    }

    @GetMapping("/jobs")
    public List<SchedJob> list(@RequestParam(required = false) String status,
                               @RequestParam(required = false) Integer limit) {
        return queue.list(status, limit);
    }

    @GetMapping("/jobs/{id}")
    public SchedJob get(@PathVariable UUID id) {
        return queue.get(id);
    }

    @GetMapping("/jobs/{id}/events")
    public List<JobEvent> events(@PathVariable UUID id) {
        return queue.events(id);
    }

    @GetMapping("/jobs/{id}/placement")
    public PlacementDecisionView placement(@PathVariable UUID id) {
        return queue.placement(id);
    }

    @PostMapping("/jobs/{id}/transitions")
    public SchedJob transition(@PathVariable UUID id,
                              @RequestBody JobTransitionRequest request) {
        return queue.transition(id, request);
    }

    @PostMapping("/jobs/{id}/runtime")
    public SchedJob reportRuntime(@PathVariable UUID id,
                                  @RequestBody JobRuntimeReportRequest request) {
        return queue.reportRuntime(id, request);
    }

    @PostMapping("/jobs/{id}/cancel")
    public SchedJob cancel(@PathVariable UUID id,
                           @RequestBody(required = false) JobCancelRequest request) {
        return queue.cancel(id, request);
    }

    @PostMapping("/queue/claim")
    public ResponseEntity<SchedJob> claim(@RequestBody JobClaimRequest request) {
        return queue.claim(request)
                .map(ResponseEntity::ok)
                .orElseGet(() -> ResponseEntity.noContent().build());
    }

    @GetMapping("/queue/stats")
    public Map<String, Object> stats() {
        return queue.stats();
    }
}
