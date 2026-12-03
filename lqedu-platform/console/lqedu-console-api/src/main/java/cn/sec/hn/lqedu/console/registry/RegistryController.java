package cn.sec.hn.lqedu.console.registry;

import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 服务侧注册入口；由 AuthFilter 以 X-LQEdu-Internal-Token 保护。
 */
@RestController
@RequestMapping("/api/internal/registry")
public class RegistryController {

    private final RegistryService registry;

    public RegistryController(RegistryService registry) {
        this.registry = registry;
    }

    @PostMapping("/manifests")
    public Map<String, Object> manifest(@RequestBody RegistryService.ManifestRequest request) {
        return registry.register(request);
    }

    @PostMapping("/instances/heartbeat")
    public Map<String, Object> heartbeat(@RequestBody RegistryService.HeartbeatRequest request) {
        return registry.heartbeat(request);
    }
}
