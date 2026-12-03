package cn.sec.hn.lqedu.console.registry;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/services")
public class ServiceHealthController {

    private final RegistryService registry;

    public ServiceHealthController(RegistryService registry) {
        this.registry = registry;
    }

    @GetMapping("/{code}/health")
    public Map<String, Object> health(@PathVariable String code,
                                      @RequestParam(defaultValue = "60") int minutes) {
        return registry.health(code, minutes);
    }

    @PostMapping("/{code}/probe")
    public Map<String, Object> probe(@PathVariable String code) {
        List<Map<String, Object>> results = registry.probeService(code);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", results.stream().allMatch(row -> Boolean.TRUE.equals(row.get("ok"))));
        body.put("results", results);
        return body;
    }

    @PostMapping("/probe")
    public Map<String, Object> probeAll() {
        List<Map<String, Object>> results = registry.probeConfiguredServices();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("ok", results.stream().allMatch(row -> Boolean.TRUE.equals(row.get("ok"))));
        body.put("count", results.size());
        body.put("results", results);
        return body;
    }
}
