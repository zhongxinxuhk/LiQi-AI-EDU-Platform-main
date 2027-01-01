package cn.sec.hn.lqedu.console.docker;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpHeaders;
import org.springframework.http.MediaType;
import org.springframework.http.ResponseEntity;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.util.Map;

/**
 * 宿主机基座 · Docker 容器编排、副本扩缩容、零停机替换与自动故障顶替 API。
 */
@RestController
@RequestMapping("/api/v1/docker")
public class DockerOrchestrationController {

    public record ScaleRequest(
            Integer desiredReplicas,
            Boolean autoFailover,
            String lbStrategy
    ) {}

    public record ReplaceRequest(
            String reason
    ) {}

    private final DockerOrchestrationService orchestrationService;

    public DockerOrchestrationController(DockerOrchestrationService orchestrationService) {
        this.orchestrationService = orchestrationService;
    }

    @GetMapping("/overview")
    public Map<String, Object> overview() {
        return orchestrationService.overview();
    }

    @PostMapping("/services/{service}/scale")
    public Map<String, Object> scale(
            @PathVariable String service,
            @RequestBody ScaleRequest request,
            HttpServletRequest httpRequest
    ) {
        int replicas = request != null && request.desiredReplicas() != null ? request.desiredReplicas() : 1;
        return orchestrationService.scaleService(
                service,
                replicas,
                request == null ? null : request.autoFailover(),
                request == null ? null : request.lbStrategy(),
                httpRequest
        );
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

    @PostMapping("/containers/{id}/replace")
    public Map<String, Object> replace(
            @PathVariable String id,
            @RequestBody(required = false) ReplaceRequest body,
            HttpServletRequest request
    ) {
        return orchestrationService.replaceContainer(id, body == null ? null : body.reason(), request);
    }

    @DeleteMapping("/containers/{id}")
    public Map<String, Object> delete(@PathVariable String id, HttpServletRequest request) {
        return orchestrationService.deleteContainer(id, request);
    }

    @PostMapping("/reconcile")
    public Map<String, Object> reconcile(HttpServletRequest request) {
        return orchestrationService.reconcileAutoFailover(request);
    }

    @GetMapping("/containers/{id}/inspect")
    public Map<String, Object> inspect(@PathVariable String id) {
        return orchestrationService.containerDiagnostics(id);
    }

    @GetMapping("/containers/{id}/logs")
    public Map<String, Object> logs(
            @PathVariable String id,
            @RequestParam(defaultValue = "120") int tail
    ) {
        return orchestrationService.containerLogs(id, tail);
    }

    @GetMapping(value = "/containers/{id}/logs/download", produces = "text/plain;charset=UTF-8")
    public ResponseEntity<byte[]> downloadLogs(
            @PathVariable String id,
            @RequestParam(defaultValue = "500") int tail
    ) {
        Map<String, Object> result = orchestrationService.containerLogs(id, tail);
        String name = String.valueOf(result.getOrDefault("name", id)).replaceAll("[^a-zA-Z0-9._-]", "_");
        String logs = String.valueOf(result.getOrDefault("logs", ""));
        return ResponseEntity.ok()
                .header(HttpHeaders.CONTENT_DISPOSITION, "attachment; filename=\"" + name + ".log\"")
                .contentType(new MediaType("text", "plain", StandardCharsets.UTF_8))
                .body(logs.getBytes(StandardCharsets.UTF_8));
    }
}
