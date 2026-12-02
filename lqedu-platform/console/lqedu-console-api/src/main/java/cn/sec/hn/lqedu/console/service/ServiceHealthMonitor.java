package cn.sec.hn.lqedu.console.service;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

import java.net.URI;
import java.util.List;
import java.util.Map;

/**
 * 已配置服务的持续健康监控：默认 15 秒探测一次，回写状态、版本与时延。
 */
@Component
public class ServiceHealthMonitor {

    private final JdbcTemplate jdbc;
    private final ServiceProbeClient probes;

    public ServiceHealthMonitor(JdbcTemplate jdbc, ServiceProbeClient probes) {
        this.jdbc = jdbc;
        this.probes = probes;
    }

    @Scheduled(fixedDelayString = "${lqedu.console.monitor.interval-ms:15000}",
            initialDelayString = "${lqedu.console.monitor.initial-delay-ms:8000}")
    public void checkAll() {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, code, endpoint FROM sys_service
                WHERE enabled = 1 AND code IS NOT NULL AND endpoint <> ''
                """);
        for (Map<String, Object> row : rows) {
            ServiceCatalog.Entry entry = ServiceCatalog.find(String.valueOf(row.get("code"))).orElse(null);
            if (entry == null) {
                continue;
            }
            String host;
            try {
                host = URI.create(String.valueOf(row.get("endpoint"))).getHost();
            } catch (RuntimeException e) {
                host = null;
            }
            if (host == null || host.isBlank()) {
                continue;
            }
            ServiceProbeClient.Result result = probes.probe(entry, host);
            String note = result.ok()
                    ? "HTTP " + result.statusCode() + " · " + result.latencyMs() + "ms"
                    + (result.version() == null ? "" : " · 版本 " + result.version())
                    : result.message();
            jdbc.update("""
                    UPDATE sys_service SET state = ?, app_version = ?, last_checked_at = datetime('now'),
                           last_note = ?, updated_at = datetime('now')
                    WHERE id = ?
                    """, result.ok() ? "UP" : "DOWN", result.version(), note, row.get("id"));
        }
    }
}