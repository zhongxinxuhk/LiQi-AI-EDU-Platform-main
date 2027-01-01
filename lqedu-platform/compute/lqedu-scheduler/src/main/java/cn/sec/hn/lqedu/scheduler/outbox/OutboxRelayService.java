package cn.sec.hn.lqedu.scheduler.outbox;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.databind.ObjectMapper;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.sql.Timestamp;
import java.time.Duration;
import java.time.Instant;
import java.util.Base64;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.UUID;

/**
 * sched.job_outbox 事务外发中继器：
 * 支持 LOG（轻量默认）、RABBITMQ_HTTP（RabbitMQ Management Publish API）和 WEBHOOK 三种投递模式，
 * 内置 FOR UPDATE SKIP LOCKED 并发抢占与最大重试死信隔离。
 */
@Service
public class OutboxRelayService {

    private static final Logger log = LoggerFactory.getLogger(OutboxRelayService.class);

    private final JdbcTemplate jdbc;
    private final ObjectMapper objectMapper;
    private final HttpClient httpClient;
    private final boolean enabled;
    private final String mode;
    private final String rabbitmqHttpUrl;
    private final String rabbitmqUsername;
    private final String rabbitmqPassword;
    private final String rabbitmqExchange;
    private final String webhookUrl;
    private final int batchSize;
    private final int maxRetries;

    @Autowired
    public OutboxRelayService(
            JdbcTemplate jdbc,
            ObjectMapper objectMapper,
            @Value("${lqedu.scheduler.outbox.enabled:true}") boolean enabled,
            @Value("${lqedu.scheduler.outbox.mode:LOG}") String mode,
            @Value("${lqedu.scheduler.outbox.rabbitmq-http-url:http://127.0.0.1:15672}") String rabbitmqHttpUrl,
            @Value("${lqedu.scheduler.outbox.rabbitmq-username:lqedu}") String rabbitmqUsername,
            @Value("${lqedu.scheduler.outbox.rabbitmq-password:}") String rabbitmqPassword,
            @Value("${lqedu.scheduler.outbox.rabbitmq-exchange:${LQEDU_MQ_EXCHANGE:lqedu.events.topic}}") String rabbitmqExchange,
            @Value("${lqedu.scheduler.outbox.webhook-url:}") String webhookUrl,
            @Value("${lqedu.scheduler.outbox.batch-size:25}") int batchSize,
            @Value("${lqedu.scheduler.outbox.max-retries:5}") int maxRetries
    ) {
        this.jdbc = jdbc;
        this.objectMapper = objectMapper;
        this.httpClient = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
        this.enabled = enabled;
        this.mode = (mode == null || mode.isBlank()) ? "LOG" : mode.trim().toUpperCase(Locale.ROOT);
        this.rabbitmqHttpUrl = rabbitmqHttpUrl == null ? "" : rabbitmqHttpUrl.replaceAll("/+$", "");
        this.rabbitmqUsername = rabbitmqUsername == null ? "" : rabbitmqUsername;
        this.rabbitmqPassword = rabbitmqPassword == null ? "" : rabbitmqPassword;
        this.rabbitmqExchange = (rabbitmqExchange == null || rabbitmqExchange.isBlank()) ? "amq.topic" : rabbitmqExchange;
        this.webhookUrl = webhookUrl == null ? "" : webhookUrl.trim();
        this.batchSize = Math.max(1, Math.min(batchSize, 200));
        this.maxRetries = Math.max(1, maxRetries);
    }

    public record OutboxRow(long id, UUID jobId, String eventType, String payload, int retryCount) {
    }

    public record FlushResult(int scanned, int published, int failed, String mode) {
    }

    @Scheduled(fixedDelayString = "${lqedu.scheduler.outbox.poll-ms:5000}",
            initialDelayString = "${lqedu.scheduler.outbox.initial-delay-ms:10000}")
    public void pollScheduled() {
        if (!enabled) {
            return;
        }
        try {
            FlushResult res = flushBatch();
            if (res.published() > 0 || res.failed() > 0) {
                log.info("Outbox 中继完成: mode={}, published={}, failed={}", res.mode(), res.published(), res.failed());
            }
        } catch (Exception ex) {
            log.warn("Outbox 定时中继异常: {}", ex.getMessage());
        }
    }

    @Transactional
    public FlushResult flushBatch() {
        List<OutboxRow> rows = jdbc.query("""
                SELECT id, job_id, event_type, payload, retry_count
                  FROM sched.job_outbox
                 WHERE published_at IS NULL
                   AND retry_count < ?
                 ORDER BY id ASC
                 LIMIT ? FOR UPDATE SKIP LOCKED
                """, (rs, rowNum) -> new OutboxRow(
                rs.getLong("id"),
                rs.getObject("job_id", UUID.class),
                rs.getString("event_type"),
                rs.getString("payload"),
                rs.getInt("retry_count")
        ), maxRetries, batchSize);

        int published = 0;
        int failed = 0;
        Instant now = Instant.now();
        for (OutboxRow row : rows) {
            try {
                dispatch(row);
                jdbc.update("UPDATE sched.job_outbox SET published_at = ?, last_error = NULL WHERE id = ?",
                        Timestamp.from(now), row.id());
                published++;
            } catch (Exception ex) {
                String err = ex.getMessage() == null ? ex.getClass().getSimpleName() : ex.getMessage();
                if (err.length() > 500) {
                    err = err.substring(0, 500);
                }
                jdbc.update("UPDATE sched.job_outbox SET retry_count = retry_count + 1, last_error = ? WHERE id = ?",
                        err, row.id());
                failed++;
            }
        }
        return new FlushResult(rows.size(), published, failed, mode);
    }

    public Map<String, Object> stats() {
        Long pending = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sched.job_outbox WHERE published_at IS NULL AND retry_count < ?",
                Long.class, maxRetries);
        Long published = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sched.job_outbox WHERE published_at IS NOT NULL",
                Long.class);
        Long deadLetter = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sched.job_outbox WHERE published_at IS NULL AND retry_count >= ?",
                Long.class, maxRetries);
        Map<String, Object> map = new LinkedHashMap<>();
        map.put("enabled", enabled);
        map.put("mode", mode);
        map.put("maxRetries", maxRetries);
        map.put("pending", pending == null ? 0L : pending);
        map.put("published", published == null ? 0L : published);
        map.put("deadLetter", deadLetter == null ? 0L : deadLetter);
        return map;
    }

    private void dispatch(OutboxRow row) throws Exception {
        switch (mode) {
            case "WEBHOOK" -> dispatchWebhook(row);
            case "RABBITMQ_HTTP" -> dispatchRabbitMqHttp(row);
            default -> log.debug("Outbox LOG relay: id={} event={} jobId={}", row.id(), row.eventType(), row.jobId());
        }
    }

    private void dispatchWebhook(OutboxRow row) throws Exception {
        if (webhookUrl.isEmpty()) {
            throw new IllegalStateException("WEBHOOK 模式未配置 lqedu.scheduler.outbox.webhook-url");
        }
        Map<String, Object> envelope = new LinkedHashMap<>();
        envelope.put("id", row.id());
        envelope.put("jobId", row.jobId().toString());
        envelope.put("eventType", row.eventType());
        envelope.put("payload", row.payload());
        HttpRequest req = HttpRequest.newBuilder(URI.create(webhookUrl))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(envelope)))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("Webhook 返回 HTTP " + resp.statusCode());
        }
    }

    private void dispatchRabbitMqHttp(OutboxRow row) throws Exception {
        if (rabbitmqHttpUrl.isEmpty()) {
            throw new IllegalStateException("RABBITMQ_HTTP 模式未配置 rabbitmq-http-url");
        }
        String endpoint = rabbitmqHttpUrl + "/api/exchanges/%2F/" + rabbitmqExchange + "/publish";
        String routingKey = row.eventType().startsWith("scheduler.")
                ? row.eventType() : "scheduler." + row.eventType();
        Map<String, Object> body = new LinkedHashMap<>();
        body.put("properties", Map.of("content_type", "application/json", "delivery_mode", 2));
        body.put("routing_key", routingKey);
        body.put("payload", row.payload());
        body.put("payload_encoding", "string");

        String basic = Base64.getEncoder().encodeToString(
                (rabbitmqUsername + ":" + rabbitmqPassword).getBytes(StandardCharsets.UTF_8));
        HttpRequest req = HttpRequest.newBuilder(URI.create(endpoint))
                .timeout(Duration.ofSeconds(5))
                .header("Content-Type", "application/json")
                .header("Authorization", "Basic " + basic)
                .POST(HttpRequest.BodyPublishers.ofString(objectMapper.writeValueAsString(body)))
                .build();
        HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
        if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
            throw new IllegalStateException("RabbitMQ HTTP Publish 返回 HTTP " + resp.statusCode());
        }
    }
}
