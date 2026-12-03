package cn.sec.hn.lqedu.console.alert;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/alerts")
public class AlertController {

    private final AlertService alerts;

    public AlertController(AlertService alerts) {
        this.alerts = alerts;
    }

    @GetMapping("/rules")
    public List<Map<String, Object>> rules() {
        return alerts.listRules();
    }

    @PostMapping("/rules")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createRule(@RequestBody AlertService.RuleRequest request,
                                          HttpServletRequest httpRequest) {
        return alerts.createRule(request, httpRequest);
    }

    @PutMapping("/rules/{id}")
    public Map<String, Object> updateRule(@PathVariable String id,
                                          @RequestBody AlertService.RuleRequest request,
                                          HttpServletRequest httpRequest) {
        return alerts.updateRule(id, request, httpRequest);
    }

    @DeleteMapping("/rules/{id}")
    @ResponseStatus(HttpStatus.NO_CONTENT)
    public void deleteRule(@PathVariable String id, HttpServletRequest httpRequest) {
        alerts.deleteRule(id, httpRequest);
    }

    @PostMapping("/rules/{id}/silence")
    public Map<String, Object> silenceRule(@PathVariable String id,
                                           @RequestBody AlertService.SilenceRequest request,
                                           HttpServletRequest httpRequest) {
        return alerts.silenceRule(id, request, httpRequest);
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events(
            @RequestParam(required = false) String status,
            @RequestParam(required = false) String severity,
            @RequestParam(required = false) String service,
            @RequestParam(defaultValue = "100") int limit) {
        return alerts.listEvents(status, severity, service, limit);
    }

    @PostMapping("/events/{id}/ack")
    public Map<String, Object> ack(@PathVariable String id, HttpServletRequest httpRequest) {
        return alerts.ackEvent(id, httpRequest);
    }

    @PostMapping("/events/{id}/silence")
    public Map<String, Object> silenceEvent(@PathVariable String id,
                                            @RequestBody AlertService.SilenceRequest request,
                                            HttpServletRequest httpRequest) {
        return alerts.silenceEvent(id, request, httpRequest);
    }

    @PostMapping("/evaluate")
    public Map<String, Object> evaluate() {
        return alerts.evaluateAll();
    }

    @GetMapping("/summary")
    public Map<String, Object> summary() {
        return alerts.summary();
    }
}
