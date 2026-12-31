package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 数据源主备复制脚本生成与延迟观测（TD §5.3.5 / ACR-7 / UI-06）。
 *
 * <p>底座只负责生成配置脚本模板与回填/观测复制延迟，不直接执行不可逆数据库主备操作。</p>
 */
@RestController
@RequestMapping("/api/v1/datasources/{datasourceId}/replication")
public class DatasourceReplicationController {

    public record ScriptRequest(String mode, String replicationUser, String slotName,
                                String primaryHost, Integer primaryPort,
                                String standbyHost, Integer standbyPort) {
    }

    public record LagReportRequest(Double lagSeconds, Boolean broken, String nodeId, String note) {
    }

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final ObjectMapper json = new ObjectMapper();

    public DatasourceReplicationController(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @GetMapping
    public Map<String, Object> get(@PathVariable String datasourceId) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        List<Map<String, Object>> repRows = jdbc.queryForList(
                "SELECT * FROM sys_replication WHERE datasource_id = ? ORDER BY updated_at DESC LIMIT 1",
                datasourceId);
        List<Map<String, Object>> nodes = jdbc.queryForList("""
                SELECT id, role, host, port, database_name, weight, enabled, state, lag_seconds, last_seen_at
                FROM sys_datasource_node WHERE datasource_id = ?
                ORDER BY CASE role WHEN 'PRIMARY' THEN 0 ELSE 1 END, created_at
                """, datasourceId);
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("datasource", ds);
        result.put("replication", repRows.isEmpty() ? null : repRows.get(0));
        result.put("nodes", nodes);
        return result;
    }

    @PostMapping("/script")
    public Map<String, Object> generateScript(@PathVariable String datasourceId,
                                              @RequestBody(required = false) ScriptRequest request,
                                              HttpServletRequest http) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        String engine = String.valueOf(ds.get("engine")).toUpperCase(Locale.ROOT);
        List<Map<String, Object>> nodes = jdbc.queryForList(
                "SELECT role, host, port, database_name FROM sys_datasource_node WHERE datasource_id = ? AND enabled = 1",
                datasourceId);
        Map<String, Object> primary = nodes.stream()
                .filter(n -> "PRIMARY".equals(n.get("role"))).findFirst().orElse(null);
        Map<String, Object> standby = nodes.stream()
                .filter(n -> "STANDBY".equals(n.get("role"))).findFirst().orElse(null);

        String pHost = firstNonBlank(request == null ? null : request.primaryHost(),
                primary == null ? null : String.valueOf(primary.get("host")),
                ds.get("host") == null ? "127.0.0.1" : String.valueOf(ds.get("host")));
        int pPort = request != null && request.primaryPort() != null ? request.primaryPort()
                : (primary != null ? ((Number) primary.get("port")).intValue()
                : (ds.get("port") != null ? ((Number) ds.get("port")).intValue() : defaultPort(engine)));
        String sHost = firstNonBlank(request == null ? null : request.standbyHost(),
                standby == null ? null : String.valueOf(standby.get("host")), "standby.internal");
        int sPort = request != null && request.standbyPort() != null ? request.standbyPort()
                : (standby != null ? ((Number) standby.get("port")).intValue() : defaultPort(engine));
        String replUser = firstNonBlank(request == null ? null : request.replicationUser(), "lqedu_repl", "lqedu_repl");
        String slot = firstNonBlank(request == null ? null : request.slotName(), "lqedu_slot_1", "lqedu_slot_1");

        String mode = normalizeMode(request == null ? null : request.mode(), engine);
        String script = buildScript(engine, mode, pHost, pPort, sHost, sPort, replUser, slot);

        Map<String, Object> config = new LinkedHashMap<>();
        config.put("engine", engine);
        config.put("primaryHost", pHost);
        config.put("primaryPort", pPort);
        config.put("standbyHost", sHost);
        config.put("standbyPort", sPort);
        config.put("replicationUser", replUser);
        config.put("slotName", slot);
        String configJson;
        try {
            configJson = json.writeValueAsString(config);
        } catch (Exception e) {
            configJson = "{}";
        }

        List<String> existing = jdbc.queryForList(
                "SELECT id FROM sys_replication WHERE datasource_id = ?", String.class, datasourceId);
        String repId;
        if (existing.isEmpty()) {
            repId = UUID.randomUUID().toString();
            jdbc.update("""
                    INSERT INTO sys_replication(id, datasource_id, mode, config_json, script_text,
                                                state, updated_at)
                    VALUES (?, ?, ?, ?, ?, 'UNKNOWN', datetime('now'))
                    """, repId, datasourceId, mode, configJson, script);
        } else {
            repId = existing.get(0);
            jdbc.update("""
                    UPDATE sys_replication
                       SET mode = ?, config_json = ?, script_text = ?, updated_at = datetime('now')
                     WHERE id = ?
                    """, mode, configJson, script, repId);
        }

        Map<String, Object> saved = jdbc.queryForMap("SELECT * FROM sys_replication WHERE id = ?", repId);
        audit.record(http, "DATASOURCE_REPLICATION_SCRIPT", "DATASOURCE", datasourceId, null,
                Map.of("replicationId", repId, "mode", mode, "engine", engine));
        return saved;
    }

    @PostMapping("/lag")
    public Map<String, Object> reportLag(@PathVariable String datasourceId,
                                         @RequestBody LagReportRequest request,
                                         HttpServletRequest http) {
        Map<String, Object> ds = requireDatasource(datasourceId);
        if (request == null || (request.lagSeconds() == null && !Boolean.TRUE.equals(request.broken()))) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "必须提供复制延迟秒数（lagSeconds）或断链标记");
        }
        double lag = request.lagSeconds() == null ? -1.0 : request.lagSeconds();
        String state;
        if (Boolean.TRUE.equals(request.broken()) || lag < 0) {
            state = "BROKEN";
        } else if (lag > 5.0) {
            state = "LAGGING";
        } else {
            state = "HEALTHY";
        }

        List<String> existing = jdbc.queryForList(
                "SELECT id FROM sys_replication WHERE datasource_id = ?", String.class, datasourceId);
        String repId;
        if (existing.isEmpty()) {
            repId = UUID.randomUUID().toString();
            String engine = String.valueOf(ds.get("engine"));
            jdbc.update("""
                    INSERT INTO sys_replication(id, datasource_id, mode, config_json, state,
                                                lag_seconds, checked_at, updated_at)
                    VALUES (?, ?, ?, '{}', ?, ?, datetime('now'), datetime('now'))
                    """, repId, datasourceId, normalizeMode(null, engine), state, lag >= 0 ? lag : null);
        } else {
            repId = existing.get(0);
            jdbc.update("""
                    UPDATE sys_replication
                       SET state = ?, lag_seconds = ?, checked_at = datetime('now'), updated_at = datetime('now')
                     WHERE id = ?
                    """, state, lag >= 0 ? lag : null, repId);
        }

        if (request.nodeId() != null && !request.nodeId().isBlank()) {
            jdbc.update("""
                    UPDATE sys_datasource_node
                       SET lag_seconds = ?, state = ?, last_seen_at = datetime('now'), updated_at = datetime('now')
                     WHERE id = ? AND datasource_id = ?
                    """, lag >= 0 ? lag : null, "BROKEN".equals(state) ? "DOWN" : "UP",
                    request.nodeId(), datasourceId);
        } else {
            jdbc.update("""
                    UPDATE sys_datasource_node
                       SET lag_seconds = ?, state = ?, last_seen_at = datetime('now'), updated_at = datetime('now')
                     WHERE datasource_id = ? AND role = 'STANDBY' AND enabled = 1
                    """, lag >= 0 ? lag : null, "BROKEN".equals(state) ? "DOWN" : "UP", datasourceId);
        }

        Map<String, Object> saved = jdbc.queryForMap("SELECT * FROM sys_replication WHERE id = ?", repId);
        audit.record(http, "DATASOURCE_REPLICATION_LAG", "DATASOURCE", datasourceId, null,
                Map.of("state", state, "lagSeconds", lag));
        return saved;
    }

    private String buildScript(String engine, String mode, String pHost, int pPort,
                               String sHost, int sPort, String replUser, String slot) {
        return switch (engine) {
            case "POSTGRESQL" -> """
                    # PostgreSQL 物理流复制配置脚本（由底座生成，请 DBA 核对后在目标库执行）
                    # 1. 主库 %s:%d postgresql.conf
                    wal_level = replica
                    max_wal_senders = 10
                    max_replication_slots = 10
                    hot_standby = on

                    # 2. 主库创建复制账号与复制槽
                    CREATE ROLE %s WITH REPLICATION LOGIN PASSWORD '<REPLACE_STRONG_PASSWORD>';
                    SELECT pg_create_physical_replication_slot('%s');

                    # 3. 备库 %s:%d 同步基线与 primary_conninfo
                    pg_basebackup -h %s -p %d -U %s -D /var/lib/postgresql/data -Fp -Xs -P -R
                    # postgresql.auto.conf:
                    primary_conninfo = 'host=%s port=%d user=%s password=<REPLACE_STRONG_PASSWORD> application_name=standby_1'
                    primary_slot_name = '%s'

                    # 4. 延迟观测 SQL（回填底座）
                    SELECT COALESCE(EXTRACT(EPOCH FROM replay_lag), 0) AS lag_seconds FROM pg_stat_replication;
                    """.formatted(pHost, pPort, replUser, slot, sHost, sPort, pHost, pPort, replUser, pHost, pPort, replUser, slot);
            case "KINGBASE" -> """
                    # KingbaseES 物理流复制配置脚本（PG 兼容模式）
                    # 1. 主库 %s:%d kingbase.conf
                    wal_level = replica
                    max_wal_senders = 10
                    max_replication_slots = 10
                    hot_standby = on

                    # 2. 主库创建复制账号
                    CREATE USER %s WITH REPLICATION PASSWORD '<REPLACE_STRONG_PASSWORD>';
                    SELECT sys_create_physical_replication_slot('%s');

                    # 3. 备库 %s:%d 配置 primary_conninfo
                    primary_conninfo = 'host=%s port=%d user=%s password=<REPLACE_STRONG_PASSWORD>'
                    primary_slot_name = '%s'

                    # 4. 延迟观测 SQL
                    SELECT COALESCE(EXTRACT(EPOCH FROM replay_lag), 0) AS lag_seconds FROM sys_stat_replication;
                    """.formatted(pHost, pPort, replUser, slot, sHost, sPort, pHost, pPort, replUser, slot);
            case "MYSQL" -> """
                    # MySQL GTID 复制配置脚本（由底座生成，请 DBA 在目标库执行）
                    # 1. 主库 %s:%d my.cnf
                    server-id = 1
                    log-bin = mysql-bin
                    binlog_format = ROW
                    gtid_mode = ON
                    enforce_gtid_consistency = ON

                    # 2. 主库创建复制账号
                    CREATE USER '%s'@'%%' IDENTIFIED BY '<REPLACE_STRONG_PASSWORD>';
                    GRANT REPLICATION SLAVE ON *.* TO '%s'@'%%';

                    # 3. 备库 %s:%d 启动复制
                    CHANGE REPLICATION SOURCE TO
                      SOURCE_HOST='%s',
                      SOURCE_PORT=%d,
                      SOURCE_USER='%s',
                      SOURCE_PASSWORD='<REPLACE_STRONG_PASSWORD>',
                      SOURCE_AUTO_POSITION=1;
                    START REPLICA;

                    # 4. 延迟观测 SQL（读取 Seconds_Behind_Source 回填底座）
                    SHOW REPLICA STATUS\\G
                    """.formatted(pHost, pPort, replUser, replUser, sHost, sPort, pHost, pPort, replUser);
            default -> """
                    # ClickHouse ReplicatedMergeTree 复制校验模板（%s）
                    # 节点：%s:%d <-> %s:%d
                    SELECT database, table, absolute_delay
                    FROM system.replicas
                    ORDER BY absolute_delay DESC;
                    """.formatted(mode, pHost, pPort, sHost, sPort);
        };
    }

    private String normalizeMode(String requested, String engine) {
        if (requested != null && !requested.isBlank()) {
            String m = requested.trim().toUpperCase(Locale.ROOT);
            if (List.of("NATIVE_STREAMING", "GTID", "REPLICATED_TABLE", "EXTERNAL_PATRONI").contains(m)) {
                return m;
            }
        }
        return switch (engine) {
            case "MYSQL" -> "GTID";
            case "CLICKHOUSE" -> "REPLICATED_TABLE";
            default -> "NATIVE_STREAMING";
        };
    }

    private Map<String, Object> requireDatasource(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT id, name, engine, role, state, host, port, database_name FROM sys_datasource WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
        }
        return rows.get(0);
    }

    private String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank() && !"null".equals(v)) {
                return v.strip();
            }
        }
        return "";
    }

    private int defaultPort(String engine) {
        return switch (engine) {
            case "KINGBASE" -> 54321;
            case "MYSQL" -> 3306;
            case "CLICKHOUSE" -> 8123;
            default -> 5432;
        };
    }
}
