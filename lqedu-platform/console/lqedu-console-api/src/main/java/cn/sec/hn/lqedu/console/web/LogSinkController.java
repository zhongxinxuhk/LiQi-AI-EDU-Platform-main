package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardOpenOption;
import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.Statement;
import java.time.Instant;
import java.time.LocalDate;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Properties;
import java.util.UUID;
import java.util.stream.Stream;

/**
 * ClickHouse 可选日志汇流与本地 spill 缓冲回灌（TD §5.3.9 / ACR-11）。
 *
 * <p>未配置 ACTIVE 状态的 ClickHouse LOG 数据源时落本地 {@code sys_log_event}；
 * 已配置 ClickHouse 时尝试直写 CH，CH 断开时自动落盘 spill JSONL 文件并支持一键回灌。</p>
 */
@Service
class LogSinkService {

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final Path spillDir;
    private final ObjectMapper json = new ObjectMapper();

    LogSinkService(JdbcTemplate jdbc, SecretCodec secrets,
                   @Value("${lqedu.logsink.spill-dir:./data/spill}") String spillDir) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.spillDir = Path.of(spillDir);
    }

    Map<String, Object> status() {
        Map<String, Object> ch = activeClickHouse();
        Integer localCount = jdbc.queryForObject("SELECT COUNT(*) FROM sys_log_event", Integer.class);
        List<Path> spillFiles = listSpillFiles();
        long spillLines = 0;
        for (Path p : spillFiles) {
            try (Stream<String> lines = Files.lines(p, StandardCharsets.UTF_8)) {
                spillLines += lines.filter(l -> !l.isBlank()).count();
            } catch (Exception ignored) {
            }
        }
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("mode", ch == null ? "LOCAL" : "CLICKHOUSE");
        out.put("clickhouseConfigured", ch != null);
        out.put("clickhouseDatasource", ch == null ? null : Map.of(
                "id", ch.get("id"),
                "name", ch.get("name"),
                "host", ch.get("host") == null ? "" : ch.get("host"),
                "port", ch.get("port") == null ? 8123 : ch.get("port"),
                "database_name", ch.get("database_name") == null ? "" : ch.get("database_name")));
        out.put("localEventCount", localCount == null ? 0 : localCount);
        out.put("spillFileCount", spillFiles.size());
        out.put("spillEventCount", spillLines);
        out.put("spillDir", spillDir.toAbsolutePath().normalize().toString());
        return out;
    }

    Map<String, Object> ingest(Map<String, Object> event) {
        Map<String, Object> normalized = normalize(event);
        Map<String, Object> ch = activeClickHouse();
        if (ch == null) {
            writeLocal(normalized);
            return Map.of("sink", "LOCAL", "id", normalized.get("id"), "spilled", false);
        }
        try {
            writeClickHouse(ch, List.of(normalized));
            return Map.of("sink", "CLICKHOUSE", "id", normalized.get("id"), "spilled", false);
        } catch (Exception ex) {
            String spillFile = writeSpill(normalized);
            return Map.of(
                    "sink", "SPILL",
                    "id", normalized.get("id"),
                    "spilled", true,
                    "spillFile", spillFile,
                    "reason", ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage());
        }
    }

    Map<String, Object> replay(boolean fallbackToLocal) {
        List<Path> files = listSpillFiles();
        Map<String, Object> ch = activeClickHouse();
        if (ch == null && !fallbackToLocal) {
            throw new ApiException(HttpStatus.CONFLICT, "未检测到启用中的 ClickHouse 日志数据源；如需回灌至本地表请勾选 fallbackToLocal");
        }
        int replayed = 0;
        int filesCleared = 0;
        List<String> errors = new ArrayList<>();
        for (Path file : files) {
            List<Map<String, Object>> batch = new ArrayList<>();
            try {
                for (String line : Files.readAllLines(file, StandardCharsets.UTF_8)) {
                    if (line.isBlank()) {
                        continue;
                    }
                    @SuppressWarnings("unchecked")
                    Map<String, Object> ev = json.readValue(line, Map.class);
                    batch.add(normalize(ev));
                }
                if (ch != null && !fallbackToLocal) {
                    writeClickHouse(ch, batch);
                } else {
                    for (Map<String, Object> ev : batch) {
                        writeLocal(ev);
                    }
                }
                Files.deleteIfExists(file);
                replayed += batch.size();
                filesCleared++;
            } catch (Exception ex) {
                errors.add(file.getFileName() + ": " + ex.getMessage());
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("replayedEvents", replayed);
        result.put("filesCleared", filesCleared);
        result.put("target", (ch != null && !fallbackToLocal) ? "CLICKHOUSE" : "LOCAL");
        result.put("errors", errors);
        return result;
    }

    List<Map<String, Object>> listLocalEvents(int limit) {
        int size = Math.max(1, Math.min(limit, 200));
        return jdbc.queryForList("""
                SELECT id, ts, level, service, instance, trace_id, span_id, user_id, action, message, attrs_json
                  FROM sys_log_event
                 ORDER BY ts DESC
                 LIMIT ?
                """, size);
    }

    private Map<String, Object> activeClickHouse() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, host, port, database_name, username, password_cipher
                  FROM sys_datasource
                 WHERE engine = 'CLICKHOUSE' AND role = 'LOG' AND state = 'ACTIVE'
                 ORDER BY updated_at DESC
                 LIMIT 1
                """);
        return rows.isEmpty() ? null : rows.get(0);
    }

    private void writeLocal(Map<String, Object> ev) {
        jdbc.update("""
                INSERT OR IGNORE INTO sys_log_event(id, ts, level, service, instance, trace_id, span_id,
                                                    user_id, action, message, attrs_json, created_at)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, datetime('now'))
                """, ev.get("id"), ev.get("ts"), ev.get("level"), ev.get("service"),
                ev.get("instance"), ev.get("trace_id"), ev.get("span_id"),
                ev.get("user_id"), ev.get("action"), ev.get("message"), ev.get("attrs_json"));
    }

    private void writeClickHouse(Map<String, Object> ch, List<Map<String, Object>> events) throws Exception {
        String host = String.valueOf(ch.get("host"));
        int port = ch.get("port") == null ? 8123 : ((Number) ch.get("port")).intValue();
        String db = ch.get("database_name") == null ? "default" : String.valueOf(ch.get("database_name"));
        String url = "jdbc:clickhouse://" + host + ":" + port + "/" + db + "?connect_timeout=3000&socket_timeout=5000";
        Properties props = new Properties();
        props.setProperty("user", ch.get("username") == null ? "default" : String.valueOf(ch.get("username")));
        String cipher = (String) ch.get("password_cipher");
        props.setProperty("password", cipher == null ? "" : secrets.decrypt(cipher));
        DriverManager.setLoginTimeout(3);
        try (Connection conn = DriverManager.getConnection(url, props)) {
            try (Statement st = conn.createStatement()) {
                st.execute("""
                        CREATE TABLE IF NOT EXISTS event (
                          ts String, level String, service String, instance String,
                          trace_id String, span_id String, user_id String, action String,
                          message String, attrs String
                        ) ENGINE = MergeTree ORDER BY (service, ts)
                        """);
            }
            try (PreparedStatement ps = conn.prepareStatement(
                    "INSERT INTO event(ts, level, service, instance, trace_id, span_id, user_id, action, message, attrs) VALUES (?,?,?,?,?,?,?,?,?,?)")) {
                for (Map<String, Object> ev : events) {
                    ps.setString(1, String.valueOf(ev.get("ts")));
                    ps.setString(2, String.valueOf(ev.get("level")));
                    ps.setString(3, String.valueOf(ev.get("service")));
                    ps.setString(4, String.valueOf(ev.get("instance")));
                    ps.setString(5, String.valueOf(ev.get("trace_id")));
                    ps.setString(6, String.valueOf(ev.get("span_id")));
                    ps.setString(7, String.valueOf(ev.get("user_id")));
                    ps.setString(8, String.valueOf(ev.get("action")));
                    ps.setString(9, String.valueOf(ev.get("message")));
                    ps.setString(10, String.valueOf(ev.get("attrs_json")));
                    ps.addBatch();
                }
                ps.executeBatch();
            }
        }
    }

    private String writeSpill(Map<String, Object> ev) {
        try {
            Files.createDirectories(spillDir);
            Path target = spillDir.resolve("spill-" + LocalDate.now() + ".jsonl");
            String line = json.writeValueAsString(ev) + "\n";
            Files.writeString(target, line, StandardCharsets.UTF_8,
                    StandardOpenOption.CREATE, StandardOpenOption.APPEND);
            return target.getFileName().toString();
        } catch (Exception e) {
            throw new IllegalStateException("写入本地 spill 缓冲文件失败：" + e.getMessage(), e);
        }
    }

    private List<Path> listSpillFiles() {
        if (!Files.exists(spillDir)) {
            return List.of();
        }
        try (Stream<Path> s = Files.list(spillDir)) {
            return s.filter(p -> p.getFileName().toString().endsWith(".jsonl")).sorted().toList();
        } catch (Exception e) {
            return List.of();
        }
    }

    private Map<String, Object> normalize(Map<String, Object> raw) {
        Map<String, Object> ev = new LinkedHashMap<>();
        ev.put("id", str(raw.get("id"), UUID.randomUUID().toString()));
        ev.put("ts", str(raw.get("ts"), Instant.now().toString()));
        ev.put("level", str(raw.get("level"), "INFO"));
        ev.put("service", str(raw.get("service"), "lqedu-console-api"));
        ev.put("instance", str(raw.get("instance"), "local"));
        ev.put("trace_id", str(raw.get("trace_id"), ""));
        ev.put("span_id", str(raw.get("span_id"), ""));
        ev.put("user_id", str(raw.get("user_id"), ""));
        ev.put("action", str(raw.get("action"), "LOG"));
        ev.put("message", str(raw.get("message"), ""));
        ev.put("attrs_json", str(raw.get("attrs_json"), "{}"));
        return ev;
    }

    private String str(Object v, String fallback) {
        return v == null || String.valueOf(v).isBlank() ? fallback : String.valueOf(v);
    }
}

@RestController
@RequestMapping("/api/v1/logsink")
public class LogSinkController {

    private final LogSinkService logSink;
    private final AuditService audit;

    public LogSinkController(LogSinkService logSink, AuditService audit) {
        this.logSink = logSink;
        this.audit = audit;
    }

    @GetMapping("/status")
    public Map<String, Object> status() {
        return logSink.status();
    }

    @GetMapping("/events")
    public List<Map<String, Object>> events(@RequestParam(defaultValue = "100") int limit) {
        return logSink.listLocalEvents(limit);
    }

    @PostMapping("/ingest")
    public Map<String, Object> ingest(@RequestBody Map<String, Object> event) {
        return logSink.ingest(event);
    }

    @PostMapping("/replay")
    public Map<String, Object> replay(@RequestParam(defaultValue = "false") boolean fallbackToLocal,
                                      HttpServletRequest http) {
        Map<String, Object> result = logSink.replay(fallbackToLocal);
        audit.record(http, "LOGSINK_SPILL_REPLAY", "LOGSINK", "spill", null, result);
        return result;
    }
}
