package cn.sec.hn.lqedu.console.task;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 任务队列配置管理：并发度、启停与暂停开关（TD §5.5.3 / UI-15）。
 */
@RestController
@RequestMapping("/api/v1/task-queues")
public class TaskQueueController {

    public record QueueUpdateRequest(Integer concurrency, Boolean enabled, Boolean paused) {
    }

    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public TaskQueueController(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list() {
        return jdbc.queryForList("""
                SELECT q.code, q.concurrency, q.enabled, q.paused, q.updated_at,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'QUEUED') AS queued_count,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'RUNNING') AS running_count,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'PAUSED') AS paused_count,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'BLOCKED') AS blocked_count
                  FROM sys_task_queue q
                 ORDER BY q.code
                """);
    }

    @PutMapping("/{code}")
    public Map<String, Object> update(@PathVariable String code,
                                      @RequestBody QueueUpdateRequest request,
                                      HttpServletRequest http) {
        Map<String, Object> before = get(code);
        int concurrency = request.concurrency() == null
                ? ((Number) before.get("concurrency")).intValue()
                : request.concurrency();
        if (concurrency < 1 || concurrency > 32) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "队列并发度必须在 1 到 32 之间");
        }
        int enabled = request.enabled() == null
                ? ((Number) before.get("enabled")).intValue()
                : (request.enabled() ? 1 : 0);
        int paused = request.paused() == null
                ? ((Number) before.get("paused")).intValue()
                : (request.paused() ? 1 : 0);

        jdbc.update("""
                UPDATE sys_task_queue
                   SET concurrency = ?, enabled = ?, paused = ?, updated_at = datetime('now')
                 WHERE code = ?
                """, concurrency, enabled, paused, code);
        Map<String, Object> after = get(code);
        audit.record(http, "TASK_QUEUE_UPDATE", "TASK_QUEUE", code, before, after);
        return after;
    }

    private Map<String, Object> get(String code) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT q.code, q.concurrency, q.enabled, q.paused, q.updated_at,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'QUEUED') AS queued_count,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'RUNNING') AS running_count,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'PAUSED') AS paused_count,
                       (SELECT COUNT(*) FROM sys_task t WHERE t.queue_code = q.code AND t.state = 'BLOCKED') AS blocked_count
                  FROM sys_task_queue q
                 WHERE q.code = ?
                """, code);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "任务队列不存在：" + code);
        }
        return new LinkedHashMap<>(rows.get(0));
    }
}
