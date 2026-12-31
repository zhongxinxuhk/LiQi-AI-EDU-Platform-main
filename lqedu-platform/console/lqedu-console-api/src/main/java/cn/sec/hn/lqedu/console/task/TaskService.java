package cn.sec.hn.lqedu.console.task;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.annotation.PreDestroy;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.web.servlet.mvc.method.annotation.SseEmitter;

import java.net.InetAddress;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.CopyOnWriteArrayList;
import java.util.concurrent.ExecutorService;
import java.util.concurrent.Executors;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * 底座任务引擎：DB 队列、租约调度、协作式状态机和 SSE 进度流。
 *
 * <p>TD §5.5。当前内置任务为服务探测与数据源探测；后续迁移、备份等任务
 * 通过 {@link TaskProbeRunner} 扩展类型即可复用同一调度/恢复链路。</p>
 */
@Service
public class TaskService {

    private static final Logger log = LoggerFactory.getLogger(TaskService.class);
    private static final Set<String> SUPPORTED_TYPES =
            Set.of("SERVICE_PROBE", "DATASOURCE_PROBE", "MIGRATE_DATASOURCE");
    private static final Set<String> TERMINAL_STATES =
            Set.of("SUCCEEDED", "FAILED", "CANCELED");
    private static final int MAX_LIMIT = 100;
    private static final int REPLAY_LIMIT = 200;

    private final JdbcTemplate jdbc;
    private final TaskProbeRunner runner;
    private final ObjectMapper json = new ObjectMapper();
    private final ExecutorService executor = Executors.newFixedThreadPool(8, runnable -> {
        Thread thread = new Thread(runnable, "lqedu-task-worker");
        thread.setDaemon(true);
        return thread;
    });
    private final List<SseEmitter> emitters = new CopyOnWriteArrayList<>();
    private final Map<String, Integer> activeAttempts = new ConcurrentHashMap<>();
    private final AtomicBoolean dispatching = new AtomicBoolean();
    private final String instanceId;
    private final boolean dispatchEnabled;
    private final int leaseSeconds;

    public TaskService(
            JdbcTemplate jdbc,
            TaskProbeRunner runner,
            @Value("${lqedu.tasks.dispatch-enabled:true}") boolean dispatchEnabled,
            @Value("${lqedu.tasks.lease-seconds:60}") int leaseSeconds) {
        this.jdbc = jdbc;
        this.runner = runner;
        this.dispatchEnabled = dispatchEnabled;
        this.leaseSeconds = Math.max(5, leaseSeconds);
        this.instanceId = instanceId();
    }

    public List<Map<String, Object>> list(int limit) {
        int size = Math.max(1, Math.min(limit, MAX_LIMIT));
        return jdbc.queryForList("""
                SELECT id, queue_code, title, type, state, priority, progress_current,
                       progress_total, message, attempts, max_attempts, timeout_seconds,
                       pause_requested, cancel_requested, lease_until, scheduled_at,
                       created_at, started_at, finished_at
                FROM sys_task
                ORDER BY created_at DESC
                LIMIT ?
                """, size);
    }

    public Map<String, Object> get(String id) {
        Map<String, Object> task = raw(id);
        if (task == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "任务不存在");
        }
        return task;
    }

    public Map<String, Object> createServiceProbe(String serviceId) {
        List<Map<String, Object>> services = jdbc.queryForList(
                "SELECT * FROM sys_service WHERE id = ?", serviceId);
        if (services.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        return enqueueProbe("SERVICE_PROBE", "serviceId", serviceId,
                "服务连通性探测 · " + services.get(0).get("name"));
    }

    public Map<String, Object> createServiceProbeByCode(String code) {
        List<Map<String, Object>> services = jdbc.queryForList(
                "SELECT * FROM sys_service WHERE code = ?", code);
        if (services.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "服务不存在");
        }
        Object endpoint = services.get(0).get("endpoint");
        if (endpoint == null || String.valueOf(endpoint).isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务尚未配置主机地址");
        }
        return enqueueProbe("SERVICE_PROBE", "serviceId",
                String.valueOf(services.get(0).get("id")),
                "服务连通性探测 · " + services.get(0).get("name"));
    }

    public Map<String, Object> createDatasourceProbe(String datasourceId) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM sys_datasource WHERE id = ?", datasourceId);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
        }
        Map<String, Object> datasource = rows.get(0);
        if (datasource.get("host") == null || datasource.get("port") == null
                || datasource.get("database_name") == null || datasource.get("username") == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "数据源缺少主机、端口、库名或用户名");
        }
        return enqueueProbe("DATASOURCE_PROBE", "datasourceId", datasourceId,
                "数据源连通性探测 · " + datasource.get("name"));
    }

    private Map<String, Object> enqueueProbe(String type, String payloadField,
                                             String payloadValue, String title) {
        String taskId = UUID.randomUUID().toString();
        String payload;
        try {
            payload = json.writeValueAsString(Map.of(payloadField, payloadValue));
        } catch (Exception exception) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "任务载荷序列化失败");
        }
        jdbc.update("""
                INSERT INTO sys_task(id, queue_code, type, title, state, payload_json,
                                     progress_current, progress_total, scheduled_at,
                                     created_by, created_at, updated_at)
                VALUES (?, 'probe', ?, ?, 'QUEUED', ?, 0, 100,
                        datetime('now'), 'console', datetime('now'), datetime('now'))
                """, taskId, type, title, payload);
        publishEvent(taskId, null, "QUEUED", "console", "任务已入队");
        dispatchNow();
        return get(taskId);
    }

    public Map<String, Object> start(String id, String actor) {
        Map<String, Object> task = requireTask(id);
        String from = state(task);
        if (!"QUEUED".equals(from)) {
            throw conflict(from, "RUNNING");
        }
        String queue = String.valueOf(task.get("queue_code"));
        if (runningCount(queue) >= queueConcurrency(queue)) {
            throw new ApiException(HttpStatus.CONFLICT, "队列并发已满，任务暂不能立即开始");
        }
        int attempt = number(task.get("attempts")) + 1;
        if (attempt > number(task.get("max_attempts"))) {
            throw new ApiException(HttpStatus.CONFLICT, "任务重试次数已用尽");
        }
        int updated = jdbc.update("""
                UPDATE sys_task SET state = 'RUNNING', attempts = ?, started_at =
                       COALESCE(started_at, datetime('now')), lease_owner = ?,
                       lease_until = datetime('now', ?), message = '已开始执行',
                       updated_at = datetime('now')
                 WHERE id = ? AND state = 'QUEUED'
                """, attempt, instanceId, leaseModifier(), id);
        if (updated == 0) {
            throw conflict(from, "RUNNING");
        }
        publishEvent(id, from, "RUNNING", actor(actor), "手动开始");
        submit(id, attempt);
        return get(id);
    }

    public Map<String, Object> pause(String id, String actor) {
        Map<String, Object> task = requireTask(id);
        String from = state(task);
        if (!"RUNNING".equals(from)) {
            throw conflict(from, "PAUSED");
        }
        jdbc.update("""
                UPDATE sys_task SET state = 'PAUSED', pause_requested = 1,
                       lease_owner = NULL, lease_until = NULL,
                       message = '已暂停，等待执行器落点', updated_at = datetime('now')
                 WHERE id = ? AND state = 'RUNNING'
                """, id);
        publishEvent(id, from, "PAUSED", actor(actor), "协作式暂停");
        return get(id);
    }

    public Map<String, Object> resume(String id, String actor) {
        Map<String, Object> task = requireTask(id);
        String from = state(task);
        if (!"PAUSED".equals(from)) {
            throw conflict(from, "QUEUED");
        }
        jdbc.update("""
                UPDATE sys_task SET state = 'QUEUED', pause_requested = 0, cancel_requested = 0,
                       lease_owner = NULL, lease_until = NULL, finished_at = NULL,
                       error_detail = NULL, scheduled_at = datetime('now'),
                       message = '已继续，重新排队', updated_at = datetime('now')
                 WHERE id = ? AND state = 'PAUSED'
                """, id);
        publishEvent(id, from, "QUEUED", actor(actor), "继续执行");
        dispatchNow();
        return get(id);
    }

    public Map<String, Object> block(String id, String actor) {
        Map<String, Object> task = requireTask(id);
        String from = state(task);
        if (!Set.of("QUEUED", "RUNNING", "PAUSED").contains(from)) {
            throw conflict(from, "BLOCKED");
        }
        jdbc.update("""
                UPDATE sys_task SET state = 'BLOCKED', pause_requested = 1,
                       lease_owner = NULL, lease_until = NULL,
                       message = '已禁止执行', updated_at = datetime('now')
                 WHERE id = ? AND state = ?
                """, id, from);
        publishEvent(id, from, "BLOCKED", actor(actor), "禁止执行");
        return get(id);
    }

    public Map<String, Object> unblock(String id, String actor) {
        Map<String, Object> task = requireTask(id);
        String from = state(task);
        if (!"BLOCKED".equals(from)) {
            throw conflict(from, "QUEUED");
        }
        jdbc.update("""
                UPDATE sys_task SET state = 'QUEUED', pause_requested = 0, cancel_requested = 0,
                       lease_owner = NULL, lease_until = NULL, finished_at = NULL,
                       error_detail = NULL, scheduled_at = datetime('now'),
                       message = '已解除禁止，重新排队', updated_at = datetime('now')
                 WHERE id = ? AND state = 'BLOCKED'
                """, id);
        publishEvent(id, from, "QUEUED", actor(actor), "解除禁止");
        dispatchNow();
        return get(id);
    }

    public Map<String, Object> cancel(String id, String actor) {
        Map<String, Object> task = requireTask(id);
        String from = state(task);
        if (TERMINAL_STATES.contains(from)) {
            throw conflict(from, "CANCELED");
        }
        jdbc.update("""
                UPDATE sys_task SET state = 'CANCELED', cancel_requested = 1, pause_requested = 1,
                       lease_owner = NULL, lease_until = NULL, finished_at = datetime('now'),
                       message = '任务已取消', updated_at = datetime('now')
                 WHERE id = ? AND state = ?
                """, id, from);
        publishEvent(id, from, "CANCELED", actor(actor), "取消任务");
        return get(id);
    }

    public Map<String, Object> retry(String id, String actor) {
        Map<String, Object> task = requireTask(id);
        String from = state(task);
        if (!"FAILED".equals(from)) {
            throw conflict(from, "QUEUED");
        }
        int attempts = number(task.get("attempts"));
        int maxAttempts = number(task.get("max_attempts"));
        if (attempts >= maxAttempts) {
            throw new ApiException(HttpStatus.CONFLICT, "任务重试次数已用尽");
        }
        jdbc.update("""
                UPDATE sys_task SET state = 'QUEUED', pause_requested = 0, cancel_requested = 0,
                       lease_owner = NULL, lease_until = NULL, finished_at = NULL,
                       error_detail = NULL, scheduled_at = datetime('now'),
                       message = '等待重试', updated_at = datetime('now')
                 WHERE id = ? AND state = 'FAILED'
                """, id);
        publishEvent(id, from, "QUEUED", actor(actor), "重试任务");
        dispatchNow();
        return get(id);
    }

    /**
     * 供控制器订阅。Last-Event-ID 为空时补最近 50 条，否则补该事件之后的增量。
     */
    public SseEmitter subscribe(String lastEventId) {
        SseEmitter emitter = new SseEmitter(0L);
        emitter.onCompletion(() -> emitters.remove(emitter));
        emitter.onTimeout(() -> {
            emitters.remove(emitter);
            emitter.complete();
        });
        emitter.onError(error -> emitters.remove(emitter));
        emitters.add(emitter);
        try {
            emitter.send(SseEmitter.event().reconnectTime(5000).comment("connected"));
            for (Map<String, Object> event : replay(lastEventId)) {
                send(emitter, event);
            }
        } catch (Exception exception) {
            emitters.remove(emitter);
            emitter.completeWithError(exception);
        }
        return emitter;
    }

    @Scheduled(fixedDelayString = "${lqedu.tasks.dispatch-interval-ms:1000}")
    public void dispatch() {
        if (!dispatchEnabled || !dispatching.compareAndSet(false, true)) {
            return;
        }
        try {
            recoverExpiredLeases();
            failTimedOut();
            List<Map<String, Object>> queues = jdbc.queryForList("""
                    SELECT code, concurrency FROM sys_task_queue
                     WHERE enabled = 1 AND paused = 0
                    """);
            for (Map<String, Object> queue : queues) {
                String code = String.valueOf(queue.get("code"));
                int capacity = number(queue.get("concurrency")) - runningCount(code);
                if (capacity <= 0) {
                    continue;
                }
                List<Map<String, Object>> candidates = jdbc.queryForList("""
                        SELECT id, attempts FROM sys_task
                         WHERE state = 'QUEUED' AND queue_code = ?
                           AND scheduled_at <= datetime('now')
                           AND type IN ('SERVICE_PROBE','DATASOURCE_PROBE','MIGRATE_DATASOURCE')
                         ORDER BY priority, scheduled_at, created_at
                         LIMIT ?
                        """, code, capacity);
                for (Map<String, Object> candidate : candidates) {
                    claim(String.valueOf(candidate.get("id")),
                            number(candidate.get("attempts")) + 1);
                }
            }
        } catch (Exception exception) {
            log.warn("任务调度失败：{}", exception.getMessage());
        } finally {
            dispatching.set(false);
        }
    }

    @Scheduled(fixedDelayString = "${lqedu.tasks.heartbeat-ms:15000}")
    public void heartbeat() {
        if (!dispatchEnabled) {
            return;
        }
        try {
            jdbc.update("""
                    UPDATE sys_task SET lease_until = datetime('now', ?), updated_at = datetime('now')
                     WHERE state = 'RUNNING' AND lease_owner = ?
                    """, leaseModifier(), instanceId);
        } catch (Exception exception) {
            log.warn("任务租约续期失败：{}", exception.getMessage());
        }
    }

    @Scheduled(fixedDelayString = "${lqedu.tasks.sse-heartbeat-ms:15000}")
    public void heartbeatEmitters() {
        for (SseEmitter emitter : emitters) {
            try {
                emitter.send(SseEmitter.event().comment("keepalive"));
            } catch (Exception exception) {
                emitters.remove(emitter);
                emitter.complete();
            }
        }
    }

    @PreDestroy
    void shutdown() {
        executor.shutdownNow();
        emitters.forEach(SseEmitter::complete);
    }

    private void dispatchNow() {
        if (dispatchEnabled) {
            dispatch();
        }
    }

    private void claim(String id, int attempt) {
        int updated = jdbc.update("""
                UPDATE sys_task SET state = 'RUNNING', attempts = ?, started_at =
                       COALESCE(started_at, datetime('now')), lease_owner = ?,
                       lease_until = datetime('now', ?), message = '调度器已接管',
                       updated_at = datetime('now')
                 WHERE id = ? AND state = 'QUEUED'
                """, attempt, instanceId, leaseModifier(), id);
        if (updated == 0) {
            return;
        }
        publishEvent(id, "QUEUED", "RUNNING", "scheduler", "调度器接管");
        submit(id, attempt);
    }

    private void submit(String taskId, int attempt) {
        if (!dispatchEnabled || activeAttempts.putIfAbsent(taskId, attempt) != null) {
            return;
        }
        executor.submit(() -> {
            try {
                execute(taskId, attempt);
            } finally {
                activeAttempts.remove(taskId, attempt);
            }
        });
    }

    private void execute(String taskId, int attempt) {
        Map<String, Object> task = raw(taskId);
        if (task == null || !"RUNNING".equals(state(task))
                || number(task.get("attempts")) != attempt) {
            return;
        }
        try {
            if (number(task.get("pause_requested")) == 1) {
                pauseFromWorker(taskId, attempt);
                return;
            }
            if (number(task.get("cancel_requested")) == 1) {
                cancelFromWorker(taskId, attempt);
                return;
            }
            TaskProbeRunner.Outcome outcome = runner.run(task);
            if (outcome.paused()) {
                pauseFromWorker(taskId, attempt);
            } else if (outcome.ok()) {
                finish(taskId, attempt, "SUCCEEDED", outcome.message(), null);
            } else {
                finish(taskId, attempt, "FAILED", outcome.message(), outcome.error());
            }
        } catch (Exception exception) {
            String note = exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage();
            if (note.length() > 400) {
                note = note.substring(0, 400);
            }
            finish(taskId, attempt, "FAILED", "任务执行失败", note);
        }
    }

    private void pauseFromWorker(String taskId, int attempt) {
        int updated = jdbc.update("""
                UPDATE sys_task SET state = 'PAUSED', lease_owner = NULL, lease_until = NULL,
                       message = '已暂停，保留检查点', updated_at = datetime('now')
                 WHERE id = ? AND state = 'RUNNING' AND attempts = ?
                """, taskId, attempt);
        if (updated > 0) {
            publishEvent(taskId, "RUNNING", "PAUSED", "worker", "协作式暂停");
        }
    }

    private void cancelFromWorker(String taskId, int attempt) {
        int updated = jdbc.update("""
                UPDATE sys_task SET state = 'CANCELED', lease_owner = NULL, lease_until = NULL,
                       finished_at = datetime('now'), message = '任务已取消',
                       updated_at = datetime('now')
                 WHERE id = ? AND state = 'RUNNING' AND attempts = ?
                """, taskId, attempt);
        if (updated > 0) {
            publishEvent(taskId, "RUNNING", "CANCELED", "worker", "协作式取消");
        }
    }

    private void finish(String taskId, int attempt, String target, String message, String error) {
        int updated = jdbc.update("""
                UPDATE sys_task SET state = ?, progress_current = progress_total,
                       message = ?, error_detail = ?, finished_at = datetime('now'),
                       lease_owner = NULL, lease_until = NULL, updated_at = datetime('now')
                 WHERE id = ? AND state = 'RUNNING' AND attempts = ?
                """, target, message, error, taskId, attempt);
        if (updated > 0) {
            publishEvent(taskId, "RUNNING", target, "worker", message);
        }
    }

    void recoverExpiredLeases() {
        List<Map<String, Object>> expired = jdbc.queryForList("""
                SELECT id, attempts, max_attempts FROM sys_task
                 WHERE state = 'RUNNING' AND lease_owner IS NOT NULL
                   AND lease_until IS NOT NULL AND lease_until < datetime('now')
                """);
        for (Map<String, Object> task : expired) {
            String id = String.valueOf(task.get("id"));
            int attempt = number(task.get("attempts"));
            boolean exhausted = attempt >= number(task.get("max_attempts"));
            String target = exhausted ? "FAILED" : "QUEUED";
            String message = exhausted
                    ? "执行租约过期，重试次数已用尽" : "执行租约过期，重新排队";
            jdbc.update("""
                    UPDATE sys_task SET state = ?, pause_requested = 0,
                           lease_owner = NULL, lease_until = NULL,
                           finished_at = CASE WHEN ? = 'FAILED' THEN datetime('now') ELSE NULL END,
                           error_detail = ?, message = ?,
                           scheduled_at = CASE WHEN ? = 'QUEUED' THEN datetime('now') ELSE scheduled_at END,
                           updated_at = datetime('now')
                     WHERE id = ? AND state = 'RUNNING'
                    """, target, target, exhausted ? message : null, message, target, id);
            activeAttempts.remove(id);
            publishEvent(id, "RUNNING", target, "scheduler", message);
        }
    }

    void failTimedOut() {
        List<Map<String, Object>> timedOut = jdbc.queryForList("""
                SELECT id, attempts FROM sys_task
                 WHERE state = 'RUNNING' AND lease_owner IS NOT NULL
                   AND started_at IS NOT NULL
                   AND datetime(started_at, '+' || timeout_seconds || ' seconds') < datetime('now')
                """);
        for (Map<String, Object> task : timedOut) {
            String id = String.valueOf(task.get("id"));
            int attempt = number(task.get("attempts"));
            int updated = jdbc.update("""
                    UPDATE sys_task SET state = 'FAILED', cancel_requested = 1,
                           lease_owner = NULL, lease_until = NULL, finished_at = datetime('now'),
                           error_detail = '任务执行超时', message = '任务执行超时',
                           updated_at = datetime('now')
                     WHERE id = ? AND state = 'RUNNING' AND attempts = ?
                    """, id, attempt);
            if (updated > 0) {
                activeAttempts.remove(id);
                publishEvent(id, "RUNNING", "FAILED", "scheduler", "任务执行超时");
            }
        }
    }

    private int runningCount(String queueCode) {
        Integer count = jdbc.queryForObject("""
                SELECT COUNT(*) FROM sys_task WHERE queue_code = ? AND state = 'RUNNING'
                """, Integer.class, queueCode);
        return count == null ? 0 : count;
    }

    private int queueConcurrency(String queueCode) {
        List<Integer> values = jdbc.queryForList(
                "SELECT concurrency FROM sys_task_queue WHERE code = ?", Integer.class, queueCode);
        return values.isEmpty() ? 2 : Math.max(1, values.get(0));
    }

    private Map<String, Object> requireTask(String id) {
        Map<String, Object> task = raw(id);
        if (task == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "任务不存在");
        }
        return task;
    }

    private Map<String, Object> raw(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, queue_code, title, type, state, priority, payload_json,
                       progress_current, progress_total, message, attempts, max_attempts,
                       timeout_seconds, pause_requested, cancel_requested, lease_owner,
                       lease_until, scheduled_at, created_at, started_at, finished_at,
                       error_detail, created_by
                FROM sys_task WHERE id = ?
                """, id);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void publishEvent(String taskId, String from, String to, String actor, String message) {
        String id = UUID.randomUUID().toString();
        String at = Instant.now().toString();
        jdbc.update("""
                INSERT INTO sys_task_event(id, task_id, from_state, to_state, actor, message, at)
                VALUES (?, ?, ?, ?, ?, ?, ?)
                """, id, taskId, from, to, actor, message, at);
        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("id", id);
        payload.put("taskId", taskId);
        payload.put("fromState", from);
        payload.put("toState", to);
        payload.put("actor", actor);
        payload.put("message", message);
        payload.put("at", at);
        broadcast(payload);
    }

    private List<Map<String, Object>> replay(String lastEventId) {
        if (lastEventId != null && !lastEventId.isBlank()) {
            List<Map<String, Object>> anchor = jdbc.queryForList(
                    "SELECT at, rowid AS seq FROM sys_task_event WHERE id = ?", lastEventId);
            if (!anchor.isEmpty()) {
                String at = String.valueOf(anchor.get(0).get("at"));
                long seq = ((Number) anchor.get(0).get("seq")).longValue();
                return jdbc.queryForList("""
                        SELECT id, task_id, from_state, to_state, actor, message, at
                          FROM sys_task_event
                         WHERE at > ? OR (at = ? AND rowid > ?)
                         ORDER BY at, rowid LIMIT ?
                        """, at, at, seq, REPLAY_LIMIT);
            }
        }
        return jdbc.queryForList("""
                SELECT * FROM (
                    SELECT id, task_id, from_state, to_state, actor, message, at, rowid AS seq
                      FROM sys_task_event ORDER BY at DESC, rowid DESC LIMIT 50
                ) ORDER BY at, seq
                """);
    }

    private void broadcast(Map<String, Object> event) {
        for (SseEmitter emitter : emitters) {
            try {
                send(emitter, event);
            } catch (Exception exception) {
                emitters.remove(emitter);
                emitter.complete();
            }
        }
    }

    private void send(SseEmitter emitter, Map<String, Object> event) throws Exception {
        String payload;
        try {
            payload = json.writeValueAsString(event);
        } catch (Exception exception) {
            payload = String.valueOf(event);
        }
        emitter.send(SseEmitter.event()
                .id(String.valueOf(event.get("id")))
                .name("task")
                .data(payload));
    }

    private String state(Map<String, Object> task) {
        return String.valueOf(task.get("state"));
    }

    private ApiException conflict(String from, String to) {
        return new ApiException(HttpStatus.CONFLICT,
                "非法任务状态转换：" + from + " → " + to + "（SYS-1009）");
    }

    private String actor(String actor) {
        return actor == null || actor.isBlank() ? "console" : actor;
    }

    private int number(Object value) {
        return value instanceof Number number ? number.intValue() : 0;
    }

    private String leaseModifier() {
        return "+" + leaseSeconds + " seconds";
    }

    private String instanceId() {
        String host;
        try {
            host = InetAddress.getLocalHost().getHostName();
        } catch (Exception exception) {
            host = "console";
        }
        return host + ":" + ProcessHandle.current().pid() + ":" + UUID.randomUUID();
    }
}
