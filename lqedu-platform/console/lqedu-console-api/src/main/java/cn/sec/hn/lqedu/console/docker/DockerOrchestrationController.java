package cn.sec.hn.lqedu.console.docker;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.Map;

/**
 * 基座控制面 · Docker 容器编排与负载均衡集群治理 API。
 */
@RestController
@RequestMapping("/api/v1/docker")
public class DockerOrchestrationController {

    private final DockerOrchestrationService orchestrationService;

    public DockerOrchestrationController(DockerOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        return orchestrationService.overview();
    }

    @PostMapping("/containers/{id}/start")
    public Map<String, Object> start(@PathVariable String id, HttpServletRequest request) {
        return orchestrationService.startContainer(id, request);
    }

    @PostMapping("/containers/{id}/stop")
    public Map<String, Object> stop(@PathVariable String id, HttpServletRequest request) {
        return orchestrationService.stopContainer(id, request);
    }

    @PostMapping("/containers/{id}/restart")
    public Map<String, Object> restart(@PathVariable String id, HttpServletRequest request) {
        return orchestrationService.restartContainer(id, request);
    }

    @GetMapping("/containers/{id}/logs")
    public Map<String, Object> logs(
            @PathVariable String id,
            @RequestParam(defaultValue = "120") int tail
    ) {
        return orchestrationService.containerLogs(id, tail);
    }
}
