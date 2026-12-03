package cn.sec.hn.lqedu.console.alert;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * SLO 定义与达标计算：可用性按探测样本加权，时延按分钟 p95 达标分钟数计算。
 * 数据来自 sys_health_minute（SQLite 仅保留 7 天，滚动窗口上限为 7 天）。
 */
@Component
public class SloService {

    public record SloRequest(String name, String serviceCode, String metric, Double target,
                             Integer thresholdMs, Integer windowDays, Boolean enabled,
                             String description) {
    }

    private static final List<String> METRICS = List.of("AVAILABILITY", "P95_LATENCY");
    private static final int RETENTION_DAYS = 7;

    private final JdbcTemplate jdbc;
    private final AuditService audit;

    public SloService(JdbcTemplate jdbc, AuditService audit) {
        this.jdbc = jdbc;
        this.audit = audit;
    }

    public List<Map<String, Object>> list() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT l.*, s.id AS service_id, s.name AS service_name
                FROM sys_slo l
                LEFT JOIN sys_service s ON s.code = l.service_code
                ORDER BY l.enabled DESC, l.service_code, l.name
                """);
        return rows.stream().map(this::view).toList();
    }

    public Map<String, Object> get(String id) {
        Map<String, Object> row = raw(id);
        return view(row);
    }

    @Transactional
    public Map<String, Object> create(SloRequest request, HttpServletRequest httpRequest) {
        SloRequest normalized = normalize(request, null);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_slo(id, service_code, name, metric, target, threshold_ms,
                                    window_days, enabled, description, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, datetime('now'), datetime('now'), 0)
                """, id, normalized.serviceCode(), normalized.name(), normalized.metric(),
                normalized.target(), normalized.thresholdMs(), normalized.windowDays(),
                normalized.enabled() ? 1 : 0, normalized.description());
        Map<String, Object> saved = get(id);
        audit.record(httpRequest, "SLO_CREATE", "SLO", id, null, saved);
        return saved;
    }

    @Transactional
    public Map<String, Object> update(String id, SloRequest request, HttpServletRequest httpRequest) {
        Map<String, Object> before = get(id);
        SloRequest normalized = normalize(request, before);
        jdbc.update("""
                UPDATE sys_slo
                SET service_code = ?, name = ?, metric = ?, target = ?, threshold_ms = ?,
                    window_days = ?, enabled = ?, description = ?,
                    updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, normalized.serviceCode(), normalized.name(), normalized.metric(),
                normalized.target(), normalized.thresholdMs(), normalized.windowDays(),
                normalized.enabled() ? 1 : 0, normalized.description(), id);
        Map<String, Object> saved = get(id);
        audit.record(httpRequest, "SLO_UPDATE", "SLO", id, before, saved);
        return saved;
    }

    @Transactional
    public void delete(String id, HttpServletRequest httpRequest) {
        Map<String, Object> before = get(id);
        jdbc.update("DELETE FROM sys_slo WHERE id = ?", id);
        audit.record(httpRequest, "SLO_DELETE", "SLO", id, before, null);
    }

    /**
     * 汇总用于告警页顶部：达标/风险/违约数量。
     */
    public Map<String, Object> summary() {
        List<Map<String, Object>> rows = list();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("total", rows.size());
        body.put("healthy", countByStatus(rows, "HEALTHY"));
        body.put("at_risk", countByStatus(rows, "AT_RISK"));
        body.put("breached", countByStatus(rows, "BREACHED"));
        body.put("no_data", countByStatus(rows, "NO_DATA"));
        return body;
    }

    private long countByStatus(List<Map<String, Object>> rows, String status) {
        return rows.stream().filter(row -> status.equals(row.get("status"))).count();
    }

    private Map<String, Object> view(Map<String, Object> row) {
        Map<String, Object> view = new LinkedHashMap<>(row);
        String metric = String.valueOf(row.get("metric"));
        double target = number(row.get("target"), 0.999);
        int windowDays = Math.toIntExact(Math.min(number(row.get("window_days"), 30),
                RETENTION_DAYS));
        Object serviceId = row.get("service_id");
        long total = 0;
        long good = 0;
        if (serviceId != null) {
            String from = Instant.now().minus(windowDays, ChronoUnit.DAYS)
                    .truncatedTo(ChronoUnit.MINUTES).toString();
            if ("AVAILABILITY".equals(metric)) {
                Map<String, Object> counts = jdbc.queryForMap("""
                        SELECT COALESCE(SUM(probes), 0) AS total,
                               COALESCE(SUM(failures), 0) AS failures
                        FROM sys_health_minute
                        WHERE service_id = ? AND minute >= ?
                        """, String.valueOf(serviceId), from);
                total = number(counts.get("total"), 0);
                good = Math.max(0, total - number(counts.get("failures"), 0));
            } else {
                Map<String, Object> counts = jdbc.queryForMap("""
                        SELECT COUNT(*) AS total,
                               COALESCE(SUM(CASE WHEN p95_latency_ms <= ? THEN 1 ELSE 0 END), 0) AS good
                        FROM sys_health_minute
                        WHERE service_id = ? AND minute >= ? AND p95_latency_ms IS NOT NULL
                        """, number(row.get("threshold_ms"), 0), String.valueOf(serviceId), from);
                total = number(counts.get("total"), 0);
                good = number(counts.get("good"), 0);
            }
        }
        double value = total == 0 ? 0 : (double) good / total;
        double budget = 1 - target;
        double remaining = budget <= 0 ? 0
                : Math.max(0, Math.min(1, (value - target) / budget)) * 100;
        String status;
        if (total == 0) {
            status = "NO_DATA";
        } else if (value < target) {
            status = "BREACHED";
        } else if (remaining < 20) {
            status = "AT_RISK";
        } else {
            status = "HEALTHY";
        }
        view.put("window_days", windowDays);
        view.put("effective_window_days", windowDays);
        view.put("total_samples", total);
        view.put("good_samples", good);
        view.put("value", total == 0 ? null : round(value, 6));
        view.put("attainment_percent", total == 0 ? null : round(value * 100, 2));
        view.put("target_percent", round(target * 100, 2));
        view.put("error_budget_remaining_percent", total == 0 ? null : round(remaining, 2));
        view.put("status", status);
        view.put("window_start", Instant.now().minus(windowDays, ChronoUnit.DAYS)
                .truncatedTo(ChronoUnit.MINUTES).toString());
        view.put("window_end", Instant.now().truncatedTo(ChronoUnit.MINUTES).toString());
        return view;
    }

    private SloRequest normalize(SloRequest request, Map<String, Object> existing) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少 SLO 内容");
        }
        String name = text(request.name());
        if (name == null && existing != null) {
            name = String.valueOf(existing.get("name"));
        }
        if (name == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少 SLO 名称");
        }
        String serviceCode = text(request.serviceCode());
        if (serviceCode == null && existing != null) {
            serviceCode = String.valueOf(existing.get("service_code"));
        }
        if (serviceCode == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少服务编码");
        }
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_service WHERE code = ?", Integer.class, serviceCode);
        if (exists == null || exists == 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务不存在：" + serviceCode);
        }
        String metric = text(request.metric());
        if (metric == null && existing != null) {
            metric = String.valueOf(existing.get("metric"));
        }
        metric = metric == null ? "AVAILABILITY" : metric.toUpperCase();
        if (!METRICS.contains(metric)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "SLO 指标不合法");
        }
        Double target = request.target();
        if (target == null && existing != null) {
            target = number(existing.get("target"), 0.999);
        }
        if (target == null || target <= 0 || target >= 1) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "目标值必须在 0 与 1 之间");
        }
        Integer thresholdMs = request.thresholdMs();
        if (thresholdMs == null && existing != null && existing.get("threshold_ms") != null) {
            thresholdMs = (int) number(existing.get("threshold_ms"), 0);
        }
        if ("P95_LATENCY".equals(metric)) {
            if (thresholdMs == null || thresholdMs <= 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "时延 SLO 必须提供阈值（毫秒）");
            }
        } else {
            thresholdMs = null;
        }
        int windowDays = request.windowDays() == null
                ? (existing == null ? 30 : (int) number(existing.get("window_days"), 30))
                : request.windowDays();
        windowDays = Math.max(1, Math.min(windowDays, RETENTION_DAYS));
        boolean enabled = request.enabled() == null
                ? existing == null || number(existing.get("enabled"), 1) == 1
                : request.enabled();
        String description = request.description() == null && existing != null
                ? (String) existing.get("description") : request.description();
        return new SloRequest(name, serviceCode, metric, target, thresholdMs, windowDays,
                enabled, description);
    }

    private Map<String, Object> raw(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT l.*, s.id AS service_id, s.name AS service_name
                FROM sys_slo l LEFT JOIN sys_service s ON s.code = l.service_code
                WHERE l.id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "SLO 不存在");
        }
        return rows.get(0);
    }

    private String text(String value) {
        return value == null || value.isBlank() ? null : value.strip();
    }

    private int number(Object value, int fallback) {
        return value instanceof Number number ? number.intValue() : fallback;
    }

    private double number(Object value, double fallback) {
        return value instanceof Number number ? number.doubleValue() : fallback;
    }

    private double round(double value, int scale) {
        double factor = Math.pow(10, scale);
        return Math.round(value * factor) / factor;
    }
}
