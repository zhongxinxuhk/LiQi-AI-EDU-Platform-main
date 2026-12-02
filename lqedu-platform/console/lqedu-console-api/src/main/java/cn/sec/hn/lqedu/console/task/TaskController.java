package cn.sec.hn.lqedu.console.task;

import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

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

    @PostMapping("/service-probe/{serviceId}")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> probe(@PathVariable String serviceId) {
        return tasks.createServiceProbe(serviceId);
    }
}