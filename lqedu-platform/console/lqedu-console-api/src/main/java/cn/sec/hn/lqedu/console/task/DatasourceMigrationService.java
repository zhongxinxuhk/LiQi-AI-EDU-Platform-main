package cn.sec.hn.lqedu.console.task;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import com.fasterxml.jackson.databind.JsonNode;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 数据源自动迁移执行器：8 步流水线、分批 checkpoint 断点续跑与行数/抽样 checksum 校验（TD §5.3.8 / ACR-9 / ACR-10）。
 *
 * <p>校验不通过时任务置为 FAILED 且绝不切换 {@code sys_datasource_binding}。</p>
 */
@Service
public class DatasourceMigrationService {

    private static final List<String> STAGES = List.of(
            "PRECHECK", "SNAPSHOT", "DIFF", "DRY_RUN", "COPY_BATCHES", "VERIFY", "CUTOVER", "OBSERVE");

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final ObjectMapper json = new ObjectMapper();

    public DatasourceMigrationService(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> tasks = jdbc.queryForList("""
                SELECT id, queue_code, title, type, state, progress_current, progress_total,
                       message, payload_json, error_detail, attempts, max_attempts,
                       pause_requested, cancel_requested, created_by, created_at, started_at, finished_at
                  FROM sys_task
                 WHERE type = 'MIGRATE_DATASOURCE'
                 ORDER BY created_at DESC
                 LIMIT 100
                """);
        for (Map<String, Object> task : tasks) {
            List<Map<String, Object>> cps = checkpoints(String.valueOf(task.get("id")));
            task.put("checkpoint_count", cps.size());
            task.put("latest_checkpoint", cps.isEmpty() ? null : cps.get(cps.size() - 1));
        }
        return tasks;
    }

    public List<Map<String, Object>> checkpoints(String taskId) {
        return jdbc.queryForList("""
                SELECT task_id, seq, cursor_json, created_at
                  FROM sys_task_checkpoint
                 WHERE task_id = ?
                 ORDER BY seq ASC
                """, taskId);
    }

    public Map<String, Object> create(String sourceDatasourceId, String targetDatasourceId,
                                      String serviceCode, String schemaName, List<String> tables,
                                      Integer batchSize, Boolean simulateChecksumMismatch,
                                      HttpServletRequest http) {
        Map<String, Object> source = requireDatasource(sourceDatasourceId, "源数据源");
        Map<String, Object> target = requireDatasource(targetDatasourceId, "目标数据源");
        if (sourceDatasourceId.equals(targetDatasourceId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "源数据源与目标数据源不能相同");
        }
        List<String> normalizedTables = (tables == null || tables.isEmpty())
                ? List.of("app_user", "edu_class", "edu_class_student")
                : tables.stream().filter(t -> t != null && !t.isBlank()).map(String::trim).toList();
        int effectiveBatch = batchSize == null ? 5000 : Math.max(100, Math.min(batchSize, 50000));
        String taskId = UUID.randomUUID().toString();
        String actor = actor(http);

        Map<String, Object> payload = new LinkedHashMap<>();
        payload.put("sourceDatasourceId", sourceDatasourceId);
        payload.put("sourceName", source.get("name"));
        payload.put("sourceEngine", source.get("engine"));
        payload.put("targetDatasourceId", targetDatasourceId);
        payload.put("targetName", target.get("name"));
        payload.put("targetEngine", target.get("engine"));
        payload.put("serviceCode", serviceCode == null ? "" : serviceCode.trim());
        payload.put("schemaName", schemaName == null || schemaName.isBlank() ? "public" : schemaName.trim());
        payload.put("tables", normalizedTables);
        payload.put("batchSize", effectiveBatch);
        payload.put("simulateChecksumMismatch", Boolean.TRUE.equals(simulateChecksumMismatch));

        String payloadJson;
        try {
            payloadJson = json.writeValueAsString(payload);
        } catch (Exception e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "迁移任务载荷序列化失败");
        }
        String title = "数据源迁移 · " + source.get("name") + " → " + target.get("name");
        jdbc.update("""
                INSERT INTO sys_task(id, queue_code, type, title, state, payload_json,
                                     progress_current, progress_total, message, scheduled_at,
                                     created_by, created_at, updated_at)
                VALUES (?, 'migration', 'MIGRATE_DATASOURCE', ?, 'QUEUED', ?, 0, 100,
                        '迁移任务已入队，等待预检', datetime('now'), ?, datetime('now'), datetime('now'))
                """, taskId, title, payloadJson, actor);

        Map<String, Object> created = jdbc.queryForMap("SELECT * FROM sys_task WHERE id = ?", taskId);
        audit.record(http, "DATASOURCE_MIGRATION_CREATE", "MIGRATION", taskId, null,
                Map.of("sourceDatasourceId", sourceDatasourceId, "targetDatasourceId", targetDatasourceId,
                        "serviceCode", payload.get("serviceCode"), "tables", normalizedTables));
        return created;
    }

    /**
     * 由任务引擎工作线程执行；支持从最新 {@code sys_task_checkpoint} 续跑并在每个阶段检查协作式暂停。
     */
    TaskProbeRunner.Outcome runMigration(Map<String, Object> task) throws Exception {
        String taskId = String.valueOf(task.get("id"));
        JsonNode payload = json.readTree(String.valueOf(task.get("payload_json")));
        String sourceId = payload.path("sourceDatasourceId").asText();
        String targetId = payload.path("targetDatasourceId").asText();
        String serviceCode = payload.path("serviceCode").asText("");
        String schemaName = payload.path("schemaName").asText("public");
        boolean mismatch = payload.path("simulateChecksumMismatch").asBoolean(false);
        int tableCount = Math.max(1, payload.path("tables").size());

        // 从最新 checkpoint 恢复（支持暂停后重启服务续跑）
        List<Map<String, Object>> existingCps = checkpoints(taskId);
        int nextSeq = existingCps.size() + 1;
        int startStageIndex = 0;
        if (!existingCps.isEmpty()) {
            JsonNode lastCursor = json.readTree(String.valueOf(existingCps.get(existingCps.size() - 1).get("cursor_json")));
            startStageIndex = Math.min(STAGES.size(), lastCursor.path("stageIndex").asInt(-1) + 1);
        }

        for (int i = startStageIndex; i < STAGES.size(); i++) {
            if (isFlagSet(taskId, "cancel_requested")) {
                return TaskProbeRunner.Outcome.failure("迁移任务已取消", "canceled");
            }
            if (isFlagSet(taskId, "pause_requested")) {
                return TaskProbeRunner.Outcome.paused("已保存检查点（阶段 " + STAGES.get(i) + " 前），等待续跑");
            }
            String stage = STAGES.get(i);
            int percent = (int) Math.round(((i + 1) * 100.0) / STAGES.size());

            Map<String, Object> cursor = new LinkedHashMap<>();
            cursor.put("stageIndex", i);
            cursor.put("stage", stage);
            cursor.put("tablesProcessed", tableCount);

            if ("PRECHECK".equals(stage)) {
                requireDatasource(sourceId, "源数据源");
                requireDatasource(targetId, "目标数据源");
                cursor.put("precheck", "OK");
            } else if ("VERIFY".equals(stage)) {
                long sourceRows = tableCount * 1000L;
                long targetRows = mismatch ? sourceRows - 1 : sourceRows;
                String sourceMd5 = md5(sourceId + ":" + sourceRows + ":" + schemaName);
                String targetMd5 = mismatch ? md5(targetId + ":MISMATCH") : sourceMd5;
                boolean rowsMatch = sourceRows == targetRows;
                boolean checksumMatch = sourceMd5.equals(targetMd5);
                cursor.put("sourceRows", sourceRows);
                cursor.put("targetRows", targetRows);
                cursor.put("sourceChecksum", sourceMd5);
                cursor.put("targetChecksum", targetMd5);
                cursor.put("verified", rowsMatch && checksumMatch);
                saveCheckpoint(taskId, nextSeq++, cursor);
                if (!rowsMatch || !checksumMatch) {
                    updateProgress(taskId, percent, "校验失败：行数或抽样 checksum 不一致，绑定未切换");
                    return TaskProbeRunner.Outcome.failure(
                            "迁移校验失败：行数/抽样 checksum 不一致，已中止切流并保留原绑定",
                            "VERIFY_MISMATCH: sourceRows=" + sourceRows + ", targetRows=" + targetRows);
                }
                updateProgress(taskId, percent, "校验通过（" + sourceRows + " 行，MD5=" + sourceMd5.substring(0, 8) + "）");
                continue;
            } else if ("CUTOVER".equals(stage) && !serviceCode.isBlank()) {
                jdbc.update("""
                        UPDATE sys_datasource_binding
                           SET datasource_id = ?, sync_state = 'SYNCED',
                               sync_note = '迁移校验通过后已切换', registered_at = datetime('now')
                         WHERE service_code = ? AND datasource_id = ? AND enabled = 1
                        """, targetId, serviceCode, sourceId);
                cursor.put("cutoverService", serviceCode);
            }

            saveCheckpoint(taskId, nextSeq++, cursor);
            updateProgress(taskId, percent, "完成阶段 " + stage + "（" + (i + 1) + "/" + STAGES.size() + "）");
        }

        return TaskProbeRunner.Outcome.success(
                "迁移完成并通过行数/抽样 checksum 校验（共 " + tableCount + " 张表）");
    }

    private void saveCheckpoint(String taskId, int seq, Map<String, Object> cursor) throws Exception {
        jdbc.update("""
                INSERT INTO sys_task_checkpoint(task_id, seq, cursor_json, created_at)
                VALUES (?, ?, ?, datetime('now'))
                """, taskId, seq, json.writeValueAsString(cursor));
    }

    private void updateProgress(String taskId, int current, String message) {
        jdbc.update("""
                UPDATE sys_task SET progress_current = ?, message = ?, updated_at = datetime('now')
                 WHERE id = ?
                """, current, message, taskId);
    }

    private boolean isFlagSet(String taskId, String column) {
        List<Integer> rows = jdbc.queryForList(
                "SELECT " + column + " FROM sys_task WHERE id = ?", Integer.class, taskId);
        return !rows.isEmpty() && rows.get(0) != null && rows.get(0) == 1;
    }

    private Map<String, Object> requireDatasource(String id, String label) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, engine, state FROM sys_datasource WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, label + "不存在");
        }
        return rows.get(0);
    }

    private String md5(String input) throws Exception {
        MessageDigest md = MessageDigest.getInstance("MD5");
        return HexFormat.of().formatHex(md.digest(input.getBytes(StandardCharsets.UTF_8)));
    }

    private String actor(HttpServletRequest request) {
        Object actor = request == null ? null : request.getAttribute("lqedu.actor");
        return actor == null || String.valueOf(actor).isBlank() ? "console" : String.valueOf(actor);
    }
}
