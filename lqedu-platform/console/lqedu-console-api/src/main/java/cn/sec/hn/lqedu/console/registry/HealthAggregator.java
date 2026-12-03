package cn.sec.hn.lqedu.console.registry;

import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.time.Instant;
import java.time.temporal.ChronoUnit;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 服务实例健康分钟聚合：保留进程内当前分钟的探测样本，按分钟计算 p95，
 * 每分钟每实例只写一行 SQLite，避免高频指标压垮底座单写者。
 */
@Component
public class HealthAggregator {

    public record Sample(boolean ok, long latencyMs) {
    }

    private record Bucket(String minute, List<Sample> samples) {
    }

    private final JdbcTemplate jdbc;
    private final Map<String, Bucket> buckets = new LinkedHashMap<>();

    public HealthAggregator(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public synchronized void record(String serviceId, String instanceKey, boolean ok, long latencyMs) {
        String minute = Instant.now().truncatedTo(ChronoUnit.MINUTES).toString();
        String key = serviceId + "\u0000" + instanceKey + "\u0000" + minute;
        Bucket bucket = buckets.computeIfAbsent(key, ignored -> new Bucket(minute, new ArrayList<>()));
        bucket.samples().add(new Sample(ok, Math.max(0, latencyMs)));

        List<Long> latencies = bucket.samples().stream()
                .map(Sample::latencyMs)
                .sorted()
                .toList();
        int index = Math.max(0, (int) Math.ceil(latencies.size() * 0.95) - 1);
        long p95 = latencies.isEmpty() ? 0 : latencies.get(Math.min(index, latencies.size() - 1));
        long sum = latencies.stream().mapToLong(Long::longValue).sum();
        long max = latencies.isEmpty() ? 0 : latencies.get(latencies.size() - 1);
        int failure = ok ? 0 : 1;

        jdbc.update("""
                INSERT INTO sys_health_minute(service_id, instance_key, minute, probes, failures,
                                              p95_latency_ms, latency_sum_ms, latency_max_ms, updated_at)
                VALUES (?, ?, ?, 1, ?, ?, ?, ?, ?)
                ON CONFLICT(service_id, instance_key, minute) DO UPDATE SET
                    probes = sys_health_minute.probes + 1,
                    failures = sys_health_minute.failures + excluded.failures,
                    p95_latency_ms = excluded.p95_latency_ms,
                    latency_sum_ms = sys_health_minute.latency_sum_ms + excluded.latency_sum_ms,
                    latency_max_ms = MAX(COALESCE(sys_health_minute.latency_max_ms, 0),
                                         COALESCE(excluded.latency_max_ms, 0)),
                    updated_at = excluded.updated_at
                """, serviceId, instanceKey, minute, failure, p95, sum, max,
                Instant.now().toString());

        if (buckets.size() > 2_000) {
            String cutoff = Instant.now().minus(3, ChronoUnit.MINUTES)
                    .truncatedTo(ChronoUnit.MINUTES).toString();
            buckets.entrySet().removeIf(entry -> entry.getValue().minute().compareTo(cutoff) < 0);
        }
    }

    public synchronized void purgeBefore(String minute) {
        buckets.entrySet().removeIf(entry -> entry.getValue().minute().compareTo(minute) < 0);
    }

    public String currentMinute() {
        return Instant.now().truncatedTo(ChronoUnit.MINUTES).toString();
    }
}
