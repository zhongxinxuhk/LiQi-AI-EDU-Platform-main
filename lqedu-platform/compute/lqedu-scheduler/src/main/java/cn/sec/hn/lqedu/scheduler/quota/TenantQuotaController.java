package cn.sec.hn.lqedu.scheduler.quota;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/scheduler/quotas")
public class TenantQuotaController {

    private final TenantQuotaService quotaService;

    public TenantQuotaController(TenantQuotaService quotaService) {
        this.quotaService = quotaService;
    }

    public record QuotaUpdateRequest(
            Integer maxConcurrentJobs,
            Integer maxGpuCount,
            Integer maxCpuCores
    ) {
    }

    @GetMapping("/{organizationId}")
    public Map<String, Object> get(@PathVariable UUID organizationId) {
        return quotaService.summary(organizationId);
    }

    @PutMapping("/{organizationId}")
    public Map<String, Object> upsert(@PathVariable UUID organizationId,
                                      @RequestBody QuotaUpdateRequest request) {
        int jobs = request != null && request.maxConcurrentJobs() != null
                ? request.maxConcurrentJobs() : TenantQuotaService.DEFAULT_MAX_JOBS;
        int gpus = request != null && request.maxGpuCount() != null
                ? request.maxGpuCount() : TenantQuotaService.DEFAULT_MAX_GPU;
        int cpus = request != null && request.maxCpuCores() != null
                ? request.maxCpuCores() : TenantQuotaService.DEFAULT_MAX_CPU;
        quotaService.upsert(organizationId, jobs, gpus, cpus);
        return quotaService.summary(organizationId);
    }
}
