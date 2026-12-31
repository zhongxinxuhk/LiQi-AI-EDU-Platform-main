package cn.sec.hn.lqedu.provisioner.bridge;

import cn.sec.hn.lqedu.provider.ComputeProvider;
import cn.sec.hn.lqedu.provider.ComputeProviderRegistry;
import cn.sec.hn.lqedu.provider.Endpoint;
import cn.sec.hn.lqedu.provider.InstanceRef;
import cn.sec.hn.lqedu.provider.LaunchResult;
import cn.sec.hn.lqedu.provider.LaunchSpec;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 异构算力供给器 SPI 管理与测试 API（Docker / OpenStack / PVE，ACR-32 / ACR-34）。
 */
@RestController
@RequestMapping("/api/provisioner/providers")
public class ProviderController {

    public record ProviderLaunchRequest(UUID attemptId, UUID jobId, UUID userId, String labId, String image) {
    }

    private final ComputeProviderRegistry registry;

    public ProviderController(ComputeProviderRegistry registry) {
        this.registry = registry;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return registry.all().stream().map(p -> {
            Map<String, Object> m = new LinkedHashMap<>();
            m.put("type", p.type().name());
            m.put("health", p.health());
            m.put("nodes", p.nodes());
            m.put("images", p.images());
            return m;
        }).toList();
    }

    @PostMapping("/{type}/launch")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> launch(@PathVariable String type,
                                      @RequestBody ProviderLaunchRequest req) {
        ComputeProvider provider = registry.require(type);
        UUID attemptId = req.attemptId() == null ? UUID.randomUUID() : req.attemptId();
        UUID jobId = req.jobId() == null ? attemptId : req.jobId();
        UUID userId = req.userId() == null ? UUID.randomUUID() : req.userId();
        String labId = req.labId() == null || req.labId().isBlank() ? "hetero-lab" : req.labId();
        String image = req.image() == null || req.image().isBlank() ? "jupyter/base-notebook:latest" : req.image();
        String basePath = "/api/workspaces/" + attemptId + "/proxy/jupyter";

        LaunchResult launched = provider.launch(new LaunchSpec(attemptId, jobId, userId, labId, image, basePath));
        Endpoint ep = provider.expose(new InstanceRef(provider.type().name(), launched.instanceId(), attemptId));
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("provider", provider.type().name());
        out.put("attemptId", attemptId);
        out.put("instanceId", launched.instanceId());
        out.put("nodeId", launched.nodeId());
        out.put("poolId", launched.poolId());
        out.put("endpoint", ep);
        return out;
    }

    @DeleteMapping("/{type}/instances/{attemptId}")
    public ResponseEntity<Void> destroy(@PathVariable String type, @PathVariable UUID attemptId) {
        ComputeProvider provider = registry.require(type);
        provider.destroy(new InstanceRef(provider.type().name(), null, attemptId));
        return ResponseEntity.noContent().build();
    }
}
