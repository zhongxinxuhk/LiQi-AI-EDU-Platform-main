package cn.sec.hn.lqedu.console.task;

import jakarta.servlet.http.HttpServletRequest;
import jakarta.servlet.http.HttpServletResponse;
import org.springframework.http.HttpStatus;
import org.springframework.http.MediaType;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestHeader;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.util.List;
import java.util.Map;

@RestController
@RequestMapping("/api/v1/tasks")
public class TaskController {

    private final TaskService tasks;

    public TaskController(TaskService tasks) {
        this.tasks = tasks;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(defaultValue = "30") int limit) {
        return tasks.list(limit);
    }

    @GetMapping("/{id}")
    public Map<String, Object> get(@PathVariable String id) {
        return tasks.get(id);
    }

    @GetMapping(value = "/stream", produces = MediaType.TEXT_EVENT_STREAM_VALUE)
    public SseEmitter stream(
            @RequestHeader(value = "Last-Event-ID", required = false) String lastEventId,
            @RequestParam(value = "lastEventId", required = false) String fallback,
            HttpServletResponse response) {
        // 避免 Umi/nginx 压缩中间件缓冲 SSE；no-transform 会让 compression 跳过该响应。
        response.setHeader("Cache-Control", "no-cache, no-transform");
        response.setHeader("X-Accel-Buffering", "no");
        String cursor = lastEventId == null || lastEventId.isBlank() ? fallback : lastEventId;
        return tasks.subscribe(cursor);
    }

    @PostMapping("/service-probe/{serviceId}")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> probe(@PathVariable String serviceId) {
        return tasks.createServiceProbe(serviceId);
    }

    @PostMapping("/{id}/start")
    public Map<String, Object> start(@PathVariable String id, HttpServletRequest request) {
        return tasks.start(id, actor(request));
    }

    @PostMapping("/{id}/pause")
    public Map<String, Object> pause(@PathVariable String id, HttpServletRequest request) {
        return tasks.pause(id, actor(request));
    }

    @PostMapping("/{id}/resume")
    public Map<String, Object> resume(@PathVariable String id, HttpServletRequest request) {
        return tasks.resume(id, actor(request));
    }

    @PostMapping("/{id}/block")
    public Map<String, Object> block(@PathVariable String id, HttpServletRequest request) {
        return tasks.block(id, actor(request));
    }

    @PostMapping("/{id}/unblock")
    public Map<String, Object> unblock(@PathVariable String id, HttpServletRequest request) {
        return tasks.unblock(id, actor(request));
    }

    @PostMapping("/{id}/cancel")
    public Map<String, Object> cancel(@PathVariable String id, HttpServletRequest request) {
        return tasks.cancel(id, actor(request));
    }

    @PostMapping("/{id}/retry")
    public Map<String, Object> retry(@PathVariable String id, HttpServletRequest request) {
        return tasks.retry(id, actor(request));
    }

    private String actor(HttpServletRequest request) {
        Object actor = request == null ? null : request.getAttribute("lqedu.actor");
        return actor == null ? "console" : String.valueOf(actor);
    }
}