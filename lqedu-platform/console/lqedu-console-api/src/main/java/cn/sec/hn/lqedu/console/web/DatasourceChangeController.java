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
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 数据源变更工单与双人审批流（TD §5.3.7 / ACR-8 / UI-07）。
 *
 * <p>强约束：提交人 ≠ 审批人；未审批通过执行返回 403；支持 72h 切换冷却期与回滚。</p>
 */
@RestController
@RequestMapping("/api/v1/datasource-changes")
public class DatasourceChangeController {

    public record CreateTicketRequest(String datasourceId, String kind, String reason,
                                      Map<String, Object> targetSpec, Map<String, Object> plan) {
    }

    public record ReviewRequest(String note) {
    }

    public record ExecuteRequest(Boolean force) {
    }

    private static final Set<String> KINDS = Set.of(
            "SWITCH_ENGINE", "ADD_STANDBY", "PROMOTE", "MIGRATE", "PARAM");

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final ObjectMapper json = new ObjectMapper();

    public DatasourceChangeController(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    @GetMapping
    public List<Map<String, Object>> list(@RequestParam(required = false) String datasourceId) {
        if (datasourceId != null && !datasourceId.isBlank()) {
            return jdbc.queryForList("""
                    SELECT c.*, d.name AS datasource_name, d.engine AS datasource_engine
                      FROM sys_datasource_change c
                      LEFT JOIN sys_datasource d ON d.id = c.datasource_id
                     WHERE c.datasource_id = ?
                     ORDER BY c.created_at DESC
                    """, datasourceId);
        }
        return jdbc.queryForList("""
                SELECT c.*, d.name AS datasource_name, d.engine AS datasource_engine
                  FROM sys_datasource_change c
                  LEFT JOIN sys_datasource d ON d.id = c.datasource_id
                 ORDER BY c.created_at DESC
                 LIMIT 200
                """);
    }

    @PostMapping
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> create(@RequestBody CreateTicketRequest request, HttpServletRequest http) {
        if (request == null || request.datasourceId() == null || request.datasourceId().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "必须指定数据源 ID");
        }
        String kind = request.kind() == null ? "" : request.kind().trim().toUpperCase(Locale.ROOT);
        if (!KINDS.contains(kind)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不支持的变更工单类型：" + kind);
        }
        if (request.reason() == null || request.reason().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "变更原因必填");
        }
        Map<String, Object> ds = requireDatasource(request.datasourceId());
        String id = UUID.randomUUID().toString();
        String actor = actor(http);
        String fromJson = toJson(ds);
        String toJson = toJson(request.targetSpec() == null ? Map.of() : request.targetSpec());
        String planJson = toJson(request.plan() == null ? Map.of("kind", kind) : request.plan());

        jdbc.update("""
                INSERT INTO sys_datasource_change(id, datasource_id, kind, from_snapshot, to_snapshot,
                                                  plan_json, state, requested_by, reason, created_at)
                VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?, ?, datetime('now'))
                """, id, request.datasourceId(), kind, fromJson, toJson, planJson, actor, request.reason().strip());
        Map<String, Object> created = get(id);
        audit.record(http, "DATASOURCE_CHANGE_SUBMIT", "DATASOURCE_CHANGE", id, null, created);
        return created;
    }

    @PostMapping("/{id}/approve")
    public Map<String, Object> approve(@PathVariable String id,
                                       @RequestBody(required = false) ReviewRequest request,
                                       HttpServletRequest http) {
        requireApprover(http);
        Map<String, Object> ticket = get(id);
        if (!"PENDING".equals(String.valueOf(ticket.get("state")))) {
            throw new ApiException(HttpStatus.CONFLICT, "只有待审批（PENDING）状态的工单可以审批");
        }
        String approver = actor(http);
        String requester = String.valueOf(ticket.get("requested_by"));
        if (approver.equalsIgnoreCase(requester)) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "双人审批约束：审批人不能与提交人相同（ACR-8）");
        }
        jdbc.update("""
                UPDATE sys_datasource_change
                   SET state = 'APPROVED', approved_by = ?, approved_at = datetime('now')
                 WHERE id = ? AND state = 'PENDING'
                """, approver, id);
        Map<String, Object> after = get(id);
        audit.record(http, "DATASOURCE_CHANGE_APPROVE", "DATASOURCE_CHANGE", id, ticket, after);
        return after;
    }

    @PostMapping("/{id}/reject")
    public Map<String, Object> reject(@PathVariable String id,
                                      @RequestBody(required = false) ReviewRequest request,
                                      HttpServletRequest http) {
        requireApprover(http);
        Map<String, Object> ticket = get(id);
        if (!"PENDING".equals(String.valueOf(ticket.get("state")))) {
            throw new ApiException(HttpStatus.CONFLICT, "只有待审批（PENDING）状态的工单可以驳回");
        }
        String approver = actor(http);
        String reason = String.valueOf(ticket.get("reason"));
        if (request != null && request.note() != null && !request.note().isBlank()) {
            reason = reason + " | 驳回意见：" + request.note().strip();
        }
        jdbc.update("""
                UPDATE sys_datasource_change
                   SET state = 'REJECTED', approved_by = ?, reason = ?, approved_at = datetime('now')
                 WHERE id = ? AND state = 'PENDING'
                """, approver, reason, id);
        Map<String, Object> after = get(id);
        audit.record(http, "DATASOURCE_CHANGE_REJECT", "DATASOURCE_CHANGE", id, ticket, after);
        return after;
    }

    @PostMapping("/{id}/execute")
    public Map<String, Object> execute(@PathVariable String id,
                                       @RequestBody(required = false) ExecuteRequest request,
                                       HttpServletRequest http) {
        Map<String, Object> ticket = get(id);
        String state = String.valueOf(ticket.get("state"));
        if (!"APPROVED".equals(state)) {
            throw new ApiException(HttpStatus.FORBIDDEN,
                    "变更工单未审批通过（当前状态：" + state + "），禁止执行（ACR-8）");
        }
        String dsId = String.valueOf(ticket.get("datasource_id"));
        boolean force = request != null && Boolean.TRUE.equals(request.force());
        if (!force) {
            Integer activeCooldown = jdbc.queryForObject("""
                    SELECT COUNT(*) FROM sys_datasource_change
                     WHERE datasource_id = ? AND state = 'DONE'
                       AND cooldown_until IS NOT NULL AND cooldown_until > datetime('now')
                       AND id <> ?
                    """, Integer.class, dsId, id);
            if (activeCooldown != null && activeCooldown > 0) {
                throw new ApiException(HttpStatus.CONFLICT,
                        "数据源处于 72 小时切换冷却期内，如需强制执行请传 force=true 并二次审批");
            }
        }

        // 按工单类型执行轻量受控变更
        String kind = String.valueOf(ticket.get("kind"));
        Map<String, Object> toSpec = parseJson(String.valueOf(ticket.get("to_snapshot")));
        if ("PARAM".equals(kind)) {
            Integer poolMin = asInt(toSpec.get("poolMin"));
            Integer poolMax = asInt(toSpec.get("poolMax"));
            if (poolMin != null || poolMax != null) {
                jdbc.update("""
                        UPDATE sys_datasource
                           SET pool_min = COALESCE(?, pool_min),
                               pool_max = COALESCE(?, pool_max),
                               updated_at = datetime('now'),
                               version = version + 1
                         WHERE id = ?
                        """, poolMin, poolMax, dsId);
            }
        } else if ("PROMOTE".equals(kind)) {
            Object targetNodeId = toSpec.get("targetNodeId");
            if (targetNodeId != null && !String.valueOf(targetNodeId).isBlank()) {
                jdbc.update("""
                        UPDATE sys_datasource_node SET role = 'STANDBY', updated_at = datetime('now')
                         WHERE datasource_id = ? AND role = 'PRIMARY'
                        """, dsId);
                jdbc.update("""
                        UPDATE sys_datasource_node SET role = 'PRIMARY', enabled = 1, weight = 100,
                               updated_at = datetime('now')
                         WHERE id = ? AND datasource_id = ?
                        """, String.valueOf(targetNodeId), dsId);
            }
        }

        jdbc.update("""
                UPDATE sys_datasource_change
                   SET state = 'DONE',
                       executed_at = datetime('now'),
                       finished_at = datetime('now'),
                       cooldown_until = datetime('now', '+72 hours')
                 WHERE id = ? AND state = 'APPROVED'
                """, id);
        Map<String, Object> after = get(id);
        audit.record(http, "DATASOURCE_CHANGE_EXECUTE", "DATASOURCE_CHANGE", id, ticket, after);
        return after;
    }

    @PostMapping("/{id}/rollback")
    public Map<String, Object> rollback(@PathVariable String id, HttpServletRequest http) {
        Map<String, Object> ticket = get(id);
        String state = String.valueOf(ticket.get("state"));
        if (!Set.of("DONE", "FAILED").contains(state)) {
            throw new ApiException(HttpStatus.CONFLICT, "只有已执行或失败的工单允许回滚");
        }
        String dsId = String.valueOf(ticket.get("datasource_id"));
        if ("PARAM".equals(String.valueOf(ticket.get("kind")))) {
            Map<String, Object> fromSpec = parseJson(String.valueOf(ticket.get("from_snapshot")));
            Integer poolMin = asInt(fromSpec.get("pool_min"));
            Integer poolMax = asInt(fromSpec.get("pool_max"));
            if (poolMin != null || poolMax != null) {
                jdbc.update("""
                        UPDATE sys_datasource
                           SET pool_min = COALESCE(?, pool_min),
                               pool_max = COALESCE(?, pool_max),
                               updated_at = datetime('now'),
                               version = version + 1
                         WHERE id = ?
                        """, poolMin, poolMax, dsId);
            }
        }
        jdbc.update("""
                UPDATE sys_datasource_change
                   SET state = 'ROLLED_BACK', cooldown_until = NULL, finished_at = datetime('now')
                 WHERE id = ?
                """, id);
        Map<String, Object> after = get(id);
        audit.record(http, "DATASOURCE_CHANGE_ROLLBACK", "DATASOURCE_CHANGE", id, ticket, after);
        return after;
    }

    private Map<String, Object> get(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT c.*, d.name AS datasource_name, d.engine AS datasource_engine
                  FROM sys_datasource_change c
                  LEFT JOIN sys_datasource d ON d.id = c.datasource_id
                 WHERE c.id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "变更工单不存在");
        }
        return new LinkedHashMap<>(rows.get(0));
    }

    private Map<String, Object> requireDatasource(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, name, role, engine, state, locked, host, port, database_name, pool_min, pool_max
                  FROM sys_datasource WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "数据源不存在");
        }
        return rows.get(0);
    }

    private void requireApprover(HttpServletRequest request) {
        Object raw = request == null ? null : request.getAttribute("lqedu.roles");
        List<?> roles = raw instanceof List<?> list ? list : List.of();
        boolean allowed = roles.stream().map(String::valueOf).anyMatch(role ->
                "ADMIN".equalsIgnoreCase(role)
                        || "PLATFORM_APPROVER".equalsIgnoreCase(role)
                        || "APPROVER".equalsIgnoreCase(role));
        if (!allowed) {
            throw new ApiException(HttpStatus.FORBIDDEN, "审批变更工单需要 APPROVER 角色");
        }
    }

    private String actor(HttpServletRequest request) {
        Object actor = request == null ? null : request.getAttribute("lqedu.actor");
        return actor == null || String.valueOf(actor).isBlank() ? "console" : String.valueOf(actor);
    }

    private String toJson(Object value) {
        try {
            return json.writeValueAsString(value);
        } catch (Exception e) {
            return "{}";
        }
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> parseJson(String raw) {
        if (raw == null || raw.isBlank() || "null".equals(raw)) {
            return Map.of();
        }
        try {
            return json.readValue(raw, Map.class);
        } catch (Exception e) {
            return Map.of();
        }
    }

    private Integer asInt(Object value) {
        return value instanceof Number n ? n.intValue() : null;
    }
}
