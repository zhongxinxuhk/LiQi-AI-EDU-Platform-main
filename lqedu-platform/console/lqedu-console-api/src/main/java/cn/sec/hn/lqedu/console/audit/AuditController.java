package cn.sec.hn.lqedu.console.audit;

import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/audit")
public class AuditController {

    private final AuditService audit;

    public AuditController(AuditService audit) {
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list(
            @RequestParam(defaultValue = "200") int limit,
            @RequestParam(required = false) String actor,
            @RequestParam(required = false) String action,
            @RequestParam(required = false) String targetType) {
        return audit.list(limit, actor, action, targetType);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable String id) {
        return audit.get(id);
    }
}