package cn.sec.hn.lqedu.console.task;

import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.Map;

/**
 * 数据源自动迁移任务接口（TD §5.3.8 / ACR-9 / ACR-10 / UI-08）。
 */
@RestController
@RequestMapping("/api/v1/migrations")
public class DatasourceMigrationController {

    public record MigrationRequest(String sourceDatasourceId, String targetDatasourceId,
                                   String serviceCode, String schemaName, List<String> tables,
                                   Integer batchSize, Boolean simulateChecksumMismatch) {
    }

    private final DatasourceMigrationService migrations;
    private final TaskService tasks;

    public DatasourceMigrationController(DatasourceMigrationService migrations, TaskService tasks) {
        this.migrations = migrations;
        this.tasks = tasks;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return migrations.list();
    }

    @GetMapping("/{taskId}/checkpoints")
    public List<Map<String, Object>> checkpoints(@PathVariable String taskId) {
        return migrations.checkpoints(taskId);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody MigrationRequest request, HttpServletRequest http) {
        Map<String, Object> created = migrations.create(
                request.sourceDatasourceId(),
                request.targetDatasourceId(),
                request.serviceCode(),
                request.schemaName(),
                request.tables(),
                request.batchSize(),
                request.simulateChecksumMismatch(),
                http);
        tasks.dispatch();
        return tasks.get(String.valueOf(created.get("id")));
    }
}
