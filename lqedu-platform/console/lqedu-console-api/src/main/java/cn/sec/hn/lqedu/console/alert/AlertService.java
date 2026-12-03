package cn.sec.hn.lqedu.console.alert;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * 告警规则与事件：规则在底座编辑，评估基于实例状态与健康分钟聚合。
 * 当前不接 Alertmanager；事件本身即归并结果，后续可把同一事件推送到通知渠道。
 */
@Component
public class AlertService {

    public record RuleRequest(String name, String serviceCode, String metric, String comparator,
                              Double threshold, Integer windowMinutes, String severity,
                              Boolean enabled, String description) {
    }

    public record SilenceRequest(Integer minutes) {
    }

    private static final List<String> METRICS = List.of(
            "INSTANCE_DOWN", "SERVICE_DOWN", "PROBE_FAILURE_RATE", "P95_LATENCY");
    private static final List<String> SEVERITIES = List.of("INFO", "WARNING", "CRITICAL");
    private static final List<String> COMPARATORS = List.of(">", ">=");

    private final JdbcTemplate jdbc;
    private final AuditService audit;
    private final SloService slos;

    public AlertService(JdbcTemplate jdbc, AuditService audit, SloService slos) {
        this.jdbc = jdbc;
        this.audit = audit;
        this.slos = slos;
    }

    public List<Map<String, Object>> listRules() {
        return jdbc.queryForList("""
                SELECT r.*, s.name AS service_name,
                       CASE WHEN r.silence_until > datetime('now') THEN 1 ELSE 0 END AS silenced
                FROM sys_alert_rule r
                LEFT JOIN sys_service s ON s.code = r.service_code
                ORDER BY r.enabled DESC, r.severity DESC, r.name
                """);
    }

    @Transactional
    public Map<String, Object> createRule(RuleRequest request, HttpServletRequest httpRequest) {
        RuleRequest normalized = normalizeRule(request, null);
        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_alert_rule(id, name, service_code, metric, comparator, threshold,
                                           window_minutes, severity, enabled, silence_until,
                                           description, created_at, updated_at, version)
                VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, NULL, ?, datetime('now'), datetime('now'), 0)
                """, id, normalized.name(), normalized.serviceCode(), normalized.metric(),
                normalized.comparator(), normalized.threshold(), normalized.windowMinutes(),
                normalized.severity(), normalized.enabled() ? 1 : 0, normalized.description());
        Map<String, Object> saved = getRule(id);
        audit.record(httpRequest, "ALERT_RULE_CREATE", "ALERT_RULE", id, null, saved);
        return saved;
    }

    @Transactional
    public Map<String, Object> updateRule(String id, RuleRequest request,
                                          HttpServletRequest httpRequest) {
        Map<String, Object> before = getRule(id);
        RuleRequest normalized = normalizeRule(request, before);
        jdbc.update("""
                UPDATE sys_alert_rule
                SET name = ?, service_code = ?, metric = ?, comparator = ?, threshold = ?,
                    window_minutes = ?, severity = ?, enabled = ?, description = ?,
                    updated_at = datetime('now'), version = version + 1
                WHERE id = ?
                """, normalized.name(), normalized.serviceCode(), normalized.metric(),
                normalized.comparator(), normalized.threshold(), normalized.windowMinutes(),
                normalized.severity(), normalized.enabled() ? 1 : 0,
                normalized.description(), id);
        Map<String, Object> saved = getRule(id);
        audit.record(httpRequest, "ALERT_RULE_UPDATE", "ALERT_RULE", id, before, saved);
        return saved;
    }

    @Transactional
    public void deleteRule(String id, HttpServletRequest httpRequest) {
        Map<String, Object> before = getRule(id);
        // sys_alert_event.rule_id 为 ON DELETE CASCADE：删除规则即删除其事件，避免留下无法再评估的孤儿事件。
        jdbc.update("DELETE FROM sys_alert_rule WHERE id = ?", id);
        audit.record(httpRequest, "ALERT_RULE_DELETE", "ALERT_RULE", id, before, null);
    }

    @Transactional
    public Map<String, Object> silenceRule(String id, SilenceRequest request,
                                           HttpServletRequest httpRequest) {
        Map<String, Object> before = getRule(id);
        int minutes = normalizeMinutes(request);
        jdbc.update("""
                UPDATE sys_alert_rule
                SET silence_until = datetime('now', ?), updated_at = datetime('now'),
                    version = version + 1
                WHERE id = ?
                """, "+" + minutes + " minutes", id);
        Map<String, Object> after = getRule(id);
        audit.record(httpRequest, "ALERT_RULE_SILENCE", "ALERT_RULE", id, before, after);
        return after;
    }

    public List<Map<String, Object>> listEvents(String status, String severity,
                                                String serviceCode, int limit) {
        StringBuilder sql = new StringBuilder("""
                SELECT e.*, r.name AS rule_name, r.metric, r.comparator, r.threshold,
                       r.window_minutes, s.name AS service_name
                FROM sys_alert_event e
                JOIN sys_alert_rule r ON r.id = e.rule_id
                LEFT JOIN sys_service s ON s.code = e.service_code
                WHERE 1 = 1
                """);
        List<Object> args = new ArrayList<>();
        if (hasText(status)) {
            sql.append(" AND e.status = ?");
            args.add(status.strip().toUpperCase());
        }
        if (hasText(severity)) {
            sql.append(" AND e.severity = ?");
            args.add(severity.strip().toUpperCase());
        }
        if (hasText(serviceCode)) {
            sql.append(" AND e.service_code = ?");
            args.add(serviceCode.strip());
        }
        sql.append("""
                 ORDER BY CASE e.status WHEN 'FIRING' THEN 0 WHEN 'ACKED' THEN 1 ELSE 2 END,
                          e.last_seen_at DESC, e.started_at DESC
                 LIMIT ?
                """);
        args.add(Math.max(1, Math.min(limit, 500)));
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    @Transactional
    public Map<String, Object> ackEvent(String id, HttpServletRequest httpRequest) {
        Map<String, Object> before = getEvent(id);
        if ("RESOLVED".equals(String.valueOf(before.get("status")))) {
            throw new ApiException(HttpStatus.CONFLICT, "事件已恢复，无需确认");
        }
        Object actorAttr = httpRequest == null ? null : httpRequest.getAttribute("lqedu.actor");
        String actor = actorAttr == null ? "console" : String.valueOf(actorAttr);
        jdbc.update("""
                UPDATE sys_alert_event
                SET status = 'ACKED', acked_at = datetime('now'), acked_by = ?,
                    updated_at = datetime('now')
                WHERE id = ? AND status = 'FIRING'
                """, actor, id);
        Map<String, Object> after = getEvent(id);
        audit.record(httpRequest, "ALERT_ACK", "ALERT_EVENT", id, before, after);
        return after;
    }

    @Transactional
    public Map<String, Object> silenceEvent(String id, SilenceRequest request,
                                            HttpServletRequest httpRequest) {
        Map<String, Object> before = getEvent(id);
        int minutes = normalizeMinutes(request);
        jdbc.update("""
                UPDATE sys_alert_event
                SET silenced_until = datetime('now', ?), updated_at = datetime('now')
                WHERE id = ?
                """, "+" + minutes + " minutes", id);
        Map<String, Object> after = getEvent(id);
        audit.record(httpRequest, "ALERT_EVENT_SILENCE", "ALERT_EVENT", id, before, after);
        return after;
    }

    public Map<String, Object> summary() {
        Map<String, Object> counts = jdbc.queryForMap("""
                SELECT COALESCE(SUM(CASE WHEN status = 'FIRING' THEN 1 ELSE 0 END), 0) AS firing,
                       COALESCE(SUM(CASE WHEN status = 'ACKED' THEN 1 ELSE 0 END), 0) AS acked,
                       COALESCE(SUM(CASE WHEN status = 'FIRING' AND severity = 'CRITICAL'
                                         THEN 1 ELSE 0 END), 0) AS critical,
                       COALESCE(SUM(CASE WHEN status = 'RESOLVED'
                                          AND resolved_at >= datetime('now', '-1 day')
                                         THEN 1 ELSE 0 END), 0) AS resolved_24h
                FROM sys_alert_event
                """);
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("firing", counts.get("firing"));
        body.put("acked", counts.get("acked"));
        body.put("critical", counts.get("critical"));
        body.put("resolved_24h", counts.get("resolved_24h"));
        body.put("rules", jdbc.queryForObject("SELECT COUNT(*) FROM sys_alert_rule", Integer.class));
        body.put("enabled_rules", jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_alert_rule WHERE enabled = 1", Integer.class));
        body.put("slo", slos.summary());
        return body;
    }

    /**
     * 即时评估所有启用规则；控制台手工触发和定时任务共用同一入口。
     */
    public synchronized Map<String, Object> evaluateAll() {
        int resolved = jdbc.update("""
                UPDATE sys_alert_event
                SET status = 'RESOLVED', resolved_at = datetime('now'), updated_at = datetime('now')
                WHERE status <> 'RESOLVED'
                  AND rule_id IN (SELECT id FROM sys_alert_rule WHERE enabled = 0)
                """);
        List<Map<String, Object>> rules = jdbc.queryForList("""
                SELECT r.*, CASE WHEN r.silence_until > datetime('now')
                                 THEN r.silence_until ELSE NULL END AS active_silence
                FROM sys_alert_rule r WHERE r.enabled = 1
                """);
        List<Map<String, Object>> services = jdbc.queryForList(
                "SELECT id, code, name, state FROM sys_service WHERE code IS NOT NULL");
        int evaluated = 0;
        int firing = 0;
        int created = 0;
        for (Map<String, Object> rule : rules) {
            String scoped = rule.get("service_code") == null
                    ? null : String.valueOf(rule.get("service_code"));
            for (Map<String, Object> service : services) {
                if (scoped != null && !scoped.equals(service.get("code"))) {
                    continue;
                }
                evaluated++;
                Double value = metricValue(rule, service);
                boolean trigger = value != null && compare(value, rule);
                String dedup = rule.get("id") + ":" + service.get("code");
                if (trigger) {
                    firing++;
                    if (fire(rule, service, value, dedup)) {
                        created++;
                    }
                } else {
                    resolved += resolve(dedup);
                }
            }
        }
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("evaluated", evaluated);
        result.put("firing", firing);
        result.put("created", created);
        result.put("resolved", resolved);
        result.put("evaluated_at", Instant.now().toString());
        return result;
    }

    @Scheduled(fixedDelayString = "${lqedu.alerts.evaluate-ms:30000}",
            initialDelayString = "${lqedu.alerts.initial-delay-ms:15000}")
    public void evaluateScheduled() {
        evaluateAll();
    }

    @Scheduled(cron = "${lqedu.alerts.retention-cron:0 40 3 * * *}")
    public void purgeResolvedEvents() {
        jdbc.update("""
                DELETE FROM sys_alert_event
                WHERE status = 'RESOLVED' AND resolved_at < datetime('now', '-90 days')
                """);
    }

    private Double metricValue(Map<String, Object> rule, Map<String, Object> service) {
        String metric = String.valueOf(rule.get("metric"));
        String serviceId = String.valueOf(service.get("id"));
        int window = number(rule.get("window_minutes"), 5);
        String from = Instant.now().minus(window, ChronoUnit.MINUTES)
                .truncatedTo(ChronoUnit.MINUTES).toString();
        switch (metric) {
            case "INSTANCE_DOWN" -> {
                Map<String, Object> counts = jdbc.queryForMap("""
                        SELECT COUNT(*) AS total,
                               COALESCE(SUM(CASE WHEN state = 'DOWN' THEN 1 ELSE 0 END), 0) AS down
                        FROM sys_service_instance WHERE service_id = ?
                        """, serviceId);
                if (number(counts.get("total"), 0) == 0) {
                    return null;
                }
                return (double) number(counts.get("down"), 0);
            }
            case "SERVICE_DOWN" -> {
                return "DOWN".equals(String.valueOf(service.get("state"))) ? 1.0 : 0.0;
            }
            case "PROBE_FAILURE_RATE" -> {
                Map<String, Object> counts = jdbc.queryForMap("""
                        SELECT COALESCE(SUM(probes), 0) AS probes,
                               COALESCE(SUM(failures), 0) AS failures
                        FROM sys_health_minute
                        WHERE service_id = ? AND minute >= ?
                        """, serviceId, from);
                long probes = (long) number(counts.get("probes"), 0);
                if (probes == 0) {
                    return null;
                }
                return number(counts.get("failures"), 0) * 100.0 / probes;
            }
            case "P95_LATENCY" -> {
                Map<String, Object> row = jdbc.queryForMap("""
                        SELECT MAX(p95_latency_ms) AS p95 FROM sys_health_minute
                        WHERE service_id = ? AND minute >= ? AND p95_latency_ms IS NOT NULL
                        """, serviceId, from);
                Object p95 = row.get("p95");
                return p95 == null ? null : (double) number(p95, 0.0);
            }
            default -> {
                return null;
            }
        }
    }

    private boolean compare(double value, Map<String, Object> rule) {
        double threshold = number(rule.get("threshold"), 0);
        return ">".equals(String.valueOf(rule.get("comparator")))
                ? value > threshold : value >= threshold;
    }

    private boolean fire(Map<String, Object> rule, Map<String, Object> service,
                         double value, String dedup) {
        String detail = detail(rule, service, value);
        String summary = rule.get("name") + " · " + service.get("name");
        Object silence = rule.get("active_silence");
        List<Map<String, Object>> active = jdbc.queryForList("""
                SELECT id FROM sys_alert_event
                WHERE dedup_key = ? AND status <> 'RESOLVED' LIMIT 1
                """, dedup);
        if (active.isEmpty()) {
            jdbc.update("""
                    INSERT INTO sys_alert_event(
                        id, rule_id, service_id, service_code, severity, status, summary, detail,
                        metric_value, dedup_key, started_at, last_seen_at, silenced_until,
                        created_at, updated_at)
                    VALUES (?, ?, ?, ?, ?, 'FIRING', ?, ?, ?, ?, datetime('now'),
                            datetime('now'), ?, datetime('now'), datetime('now'))
                    """, UUID.randomUUID().toString(), rule.get("id"), service.get("id"),
                    service.get("code"), rule.get("severity"), summary, detail, value, dedup,
                    silence);
            return true;
        }
        jdbc.update("""
                UPDATE sys_alert_event
                SET severity = ?, summary = ?, detail = ?, metric_value = ?,
                    status = CASE WHEN status = 'ACKED' THEN 'ACKED' ELSE 'FIRING' END,
                    last_seen_at = datetime('now'),
                    silenced_until = COALESCE(?, silenced_until),
                    updated_at = datetime('now')
                WHERE id = ?
                """, rule.get("severity"), summary, detail, value, silence,
                active.get(0).get("id"));
        return false;
    }

    private int resolve(String dedup) {
        return jdbc.update("""
                UPDATE sys_alert_event
                SET status = 'RESOLVED', resolved_at = datetime('now'), updated_at = datetime('now')
                WHERE dedup_key = ? AND status <> 'RESOLVED'
                """, dedup);
    }

    private String detail(Map<String, Object> rule, Map<String, Object> service, double value) {
        String metric = String.valueOf(rule.get("metric"));
        String comparator = String.valueOf(rule.get("comparator"));
        double threshold = number(rule.get("threshold"), 0);
        int window = number(rule.get("window_minutes"), 5);
        return switch (metric) {
            case "INSTANCE_DOWN" -> "离线实例 " + (long) value + " 个 " + comparator + " "
                    + (long) threshold + " 个";
            case "SERVICE_DOWN" -> "服务状态 " + service.get("state") + "（所有实例不可用）";
            case "PROBE_FAILURE_RATE" -> String.format(Locale.ROOT,
                    "探测失败率 %.1f%% %s %.1f%%（近 %d 分钟）", value, comparator, threshold,
                    window);
            case "P95_LATENCY" -> String.format(Locale.ROOT,
                    "P95 时延 %.0fms %s %.0fms（近 %d 分钟）", value, comparator, threshold,
                    window);
            default -> "指标值 " + value;
        };
    }

    private RuleRequest normalizeRule(RuleRequest request, Map<String, Object> existing) {
        if (request == null) {
            request = new RuleRequest(null, null, null, null, null, null, null, null, null);
        }
        String name = text(request.name());
        if (name == null && existing != null) {
            name = String.valueOf(existing.get("name"));
        }
        if (name == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少规则名称");
        }
        String serviceCode = request.serviceCode() != null ? text(request.serviceCode())
                : existing == null ? null : (String) existing.get("service_code");
        if (serviceCode != null) {
            Integer exists = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sys_service WHERE code = ?", Integer.class, serviceCode);
            if (exists == null || exists == 0) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "服务不存在：" + serviceCode);
            }
        }
        String metric = request.metric() != null ? request.metric().strip().toUpperCase()
                : existing == null ? "SERVICE_DOWN" : String.valueOf(existing.get("metric"));
        if (!METRICS.contains(metric)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "告警指标不合法");
        }
        String comparator = request.comparator() != null
                ? request.comparator().strip()
                : existing == null ? ">=" : String.valueOf(existing.get("comparator"));
        if (!COMPARATORS.contains(comparator)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "比较符不合法");
        }
        double threshold = request.threshold() != null ? request.threshold()
                : existing == null ? 1 : number(existing.get("threshold"), 1);
        if (threshold < 0) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "阈值不能为负数");
        }
        if ("PROBE_FAILURE_RATE".equals(metric) && threshold > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "失败率阈值应在 0-100 之间");
        }
        int window = request.windowMinutes() != null ? request.windowMinutes()
                : existing == null ? 5 : number(existing.get("window_minutes"), 5);
        if (window < 1 || window > 1440) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "窗口需在 1-1440 分钟之间");
        }
        String severity = request.severity() != null
                ? request.severity().strip().toUpperCase()
                : existing == null ? "WARNING" : String.valueOf(existing.get("severity"));
        if (!SEVERITIES.contains(severity)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "告警级别不合法");
        }
        boolean enabled = request.enabled() != null ? request.enabled()
                : existing == null || number(existing.get("enabled"), 1) == 1;
        String description = request.description() != null
                ? request.description()
                : existing == null ? null : (String) existing.get("description");
        return new RuleRequest(name, serviceCode, metric, comparator, threshold, window,
                severity, enabled, description);
    }

    private int normalizeMinutes(SilenceRequest request) {
        Integer minutes = request == null ? null : request.minutes();
        if (minutes == null || minutes < 1 || minutes > 10_080) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "静默时长需在 1-10080 分钟之间");
        }
        return minutes;
    }

    private Map<String, Object> getRule(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT r.*, s.name AS service_name,
                       CASE WHEN r.silence_until > datetime('now') THEN 1 ELSE 0 END AS silenced
                FROM sys_alert_rule r
                LEFT JOIN sys_service s ON s.code = r.service_code
                WHERE r.id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "告警规则不存在");
        }
        return rows.get(0);
    }

    private Map<String, Object> getEvent(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT e.*, r.name AS rule_name, r.metric, r.comparator, r.threshold,
                       r.window_minutes, s.name AS service_name
                FROM sys_alert_event e
                JOIN sys_alert_rule r ON r.id = e.rule_id
                LEFT JOIN sys_service s ON s.code = e.service_code
                WHERE e.id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "告警事件不存在");
        }
        return rows.get(0);
    }

    private boolean hasText(String value) {
        return value != null && !value.isBlank();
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
}
