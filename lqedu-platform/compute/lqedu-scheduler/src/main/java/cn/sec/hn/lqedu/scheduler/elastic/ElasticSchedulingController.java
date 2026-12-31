package cn.sec.hn.lqedu.scheduler.elastic;

import cn.sec.hn.lqedu.scheduler.job.SchedJob;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.time.Instant;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 混合 GPU 弹性调度 REST API（κ 算力当量视图、时间窗预约、跨池借用与到期归还、检查点抢占）[TD-6.2 / ACR-32,33]。
 */
@RestController
@RequestMapping("/api/scheduler")
public class ElasticSchedulingController {

    public record ReservationRequest(
            String poolId, String courseCode, String classId, String imageId,
            Double gpuKappa, Integer cpuCores, Instant startAt, Instant endAt, String createdBy) {
    }

    public record BorrowRequest(
            String fromPoolId, String toPoolId, UUID jobId,
            Double gpuKappa, Integer cpuCores, Integer leaseSeconds) {
    }

    public record ReturnBorrowRequest(String artifactS3Uri) {
    }

    public record PreemptRequest(String reason) {
    }

    private final ElasticSchedulingService elastic;

    public ElasticSchedulingController(ElasticSchedulingService elastic) {
        this.elastic = elastic;
    }

    @GetMapping("/kappa-view")
    public Map<String, Object> kappaView() {
        return elastic.kappaResourceView();
    }

    @GetMapping("/reservations")
    public List<Map<String, Object>> listReservations(@RequestParam(required = false) String poolId) {
        return elastic.listReservations(poolId);
    }

    @PostMapping("/reservations")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createReservation(@RequestBody ReservationRequest req) {
        return elastic.createReservation(
                req.poolId(), req.courseCode(), req.classId(), req.imageId(),
                req.gpuKappa(), req.cpuCores(), req.startAt(), req.endAt(), req.createdBy());
    }

    @PostMapping("/reservations/{id}/prewarm")
    public Map<String, Object> prewarmReservation(@PathVariable UUID id) {
        return elastic.markPrewarmed(id);
    }

    @GetMapping("/borrows")
    public List<Map<String, Object>> listBorrows(@RequestParam(required = false) String state) {
        return elastic.listBorrows(state);
    }

    @PostMapping("/borrows")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createBorrow(@RequestBody BorrowRequest req) {
        return elastic.createBorrow(
                req.fromPoolId(), req.toPoolId(), req.jobId(),
                req.gpuKappa(), req.cpuCores(), req.leaseSeconds());
    }

    @PostMapping("/borrows/{id}/return")
    public Map<String, Object> returnBorrow(@PathVariable UUID id,
                                            @RequestBody(required = false) ReturnBorrowRequest req) {
        return elastic.returnBorrow(id, req == null ? null : req.artifactS3Uri());
    }

    @PostMapping("/borrows/reclaim-expired")
    public Map<String, Object> reclaimExpired() {
        int reclaimed = elastic.reclaimExpiredBorrows();
        return Map.of("reclaimed", reclaimed);
    }

    @PostMapping("/jobs/{id}/preempt")
    public SchedJob preempt(@PathVariable UUID id, @RequestBody(required = false) PreemptRequest req) {
        return elastic.preemptJob(id, req == null ? null : req.reason());
    }
}
