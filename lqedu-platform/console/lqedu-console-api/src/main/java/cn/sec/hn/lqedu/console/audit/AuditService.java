package cn.sec.hn.lqedu.console.audit;

import cn.sec.hn.lqedu.common.error.ApiException;
import com.fasterxml.jackson.databind.ObjectMapper;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 审计写入与查询。写操作只追加，不提供修改/删除入口。
 */
@Service
public class AuditService {

    private static final Logger log = LoggerFactory.getLogger(AuditService.class);
    private static final int MAX_JSON_CHARS = 60_000;

    private final JdbcTemplate jdbc;
    private final ObjectMapper mapper = new ObjectMapper();

    public AuditService(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public void record(HttpServletRequest request, String action, String targetType,
                       String targetId, Object before, Object after) {
        try {
            String actor = request == null ? null : (String) request.getAttribute("lqedu.actor");
            String ip = request == null ? null : clientIp(request);
            String requestId = request == null ? null : request.getHeader("X-Request-Id");
            jdbc.update("""
                    INSERT INTO sys_operation_log(id, actor, action, target_type, target_id,
                                                   before_json, after_json, ip, request_id, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, datetime('now'))
                    """, UUID.randomUUID().toString(), blankTo(actor, "console"),
                    action, targetType, targetId, json(before), json(after), ip, requestId);
        } catch (Exception exception) {
            log.warn("审计写入失败：{} {}", action, exception.getMessage());
        }
    }

    public List<Map<String, Object>> list(int limit, String actor, String action, String targetType) {
        int size = Math.max(1, Math.min(limit, 500));
        StringBuilder sql = new StringBuilder("""
                SELECT id, actor, action, target_type, target_id, before_json, after_json,
                       ip, request_id, created_at
                FROM sys_operation_log WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (hasText(actor)) {
            sql.append(" AND actor = ?");
            args.add(actor.strip());
        }
        if (hasText(action)) {
            sql.append(" AND action = ?");
            args.add(action.strip());
        }
        if (hasText(targetType)) {
            sql.append(" AND target_type = ?");
            args.add(targetType.strip());
        }
        sql.append(" ORDER BY created_at DESC, rowid DESC LIMIT ?");
        args.add(size);
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Map<String, Object> get(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, actor, action, target_type, target_id, before_json, after_json,
                       ip, request_id, created_at
                FROM sys_operation_log WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "审计记录不存在");
        }
        return rows.get(0);
    }

    private String clientIp(HttpServletRequest request) {
        String forwarded = request.getHeader("X-Forwarded-For");
        if (hasText(forwarded)) {
            return forwarded.split(",")[0].strip();
        }
        return request.getRemoteAddr();
    }

    private String json(Object value) {
        if (value == null) {
            return null;
        }
        try {
            String text = mapper.writeValueAsString(value);
            return text.length() > MAX_JSON_CHARS ? text.substring(0, MAX_JSON_CHARS) : text;
        } catch (Exception exception) {
            return String.valueOf(value);
        }
    }

    private String blankTo(String value, String fallback) {
        return hasText(value) ? value : fallback;
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
    }
}