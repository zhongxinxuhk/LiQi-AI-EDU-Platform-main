package cn.sec.hn.lqedu.scheduler.job;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.scheduler.outbox.OutboxRelayService;
import cn.sec.hn.lqedu.scheduler.quota.TenantQuotaService;
import com.sun.net.httpserver.HttpServer;
import org.flywaydb.core.Flyway;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DriverManagerDataSource;
import tools.jackson.databind.ObjectMapper;

import java.net.InetSocketAddress;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class SchedulerProductionHardeningTest {

    private JdbcTemplate newMigratedJdbc(String dbName) {
        DriverManagerDataSource ds = new DriverManagerDataSource(
                "jdbc:h2:mem:" + dbName + ";MODE=PostgreSQL;DATABASE_TO_LOWER=TRUE;DB_CLOSE_DELAY=-1",
                "sa", "");
        Flyway.configure()
                .dataSource(ds)
                .schemas("sched")
                .createSchemas(true)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load()
                .migrate();
        return new JdbcTemplate(ds);
    }

    @Test
    void tenantQuotaGuardsConcurrentJobsAndGpuUsage() {
        JdbcTemplate jdbc = newMigratedJdbc("quota_guard_" + UUID.randomUUID().toString().replace("-", ""));
        JobRepository repo = new JobRepository(jdbc);
        TenantQuotaService quota = new TenantQuotaService(jdbc);
        JobQueueService queue = new JobQueueService(repo, null, new ObjectMapper(), 60, quota);

        UUID orgId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        quota.upsert(orgId, 2, 2, 8);

        SchedJob j1 = queue.submit(new JobSubmitRequest(
                userId, "lab-1", "NOTEBOOK", "pytorch:2.4", 50, false, 2, 2048, 1, null), orgId);
        assertThat(j1.status()).isEqualTo(JobStatus.QUEUED);

        // Requesting 2 GPUs exceeds remaining 1 GPU -> 429
        assertThatThrownBy(() -> queue.submit(new JobSubmitRequest(
                userId, "lab-2", "TRAINING", "pytorch:2.4", 50, false, 2, 2048, 2, null), orgId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        // Requesting 1 GPU fits -> total active 2/2 jobs, 2/2 GPUs
        SchedJob j2 = queue.submit(new JobSubmitRequest(
                userId, "lab-2", "NOTEBOOK", "pytorch:2.4", 50, false, 2, 2048, 1, null), orgId);
        assertThat(j2.status()).isEqualTo(JobStatus.QUEUED);

        // 3rd job exceeds maxConcurrentJobs=2 -> 429
        assertThatThrownBy(() -> queue.submit(new JobSubmitRequest(
                userId, "lab-3", "NOTEBOOK", "pytorch:2.4", 50, false, 1, 1024, 0, null), orgId))
                .isInstanceOf(ApiException.class)
                .satisfies(ex -> assertThat(((ApiException) ex).status()).isEqualTo(HttpStatus.TOO_MANY_REQUESTS));

        Map<String, Object> summary = quota.summary(orgId);
        assertThat(summary.get("activeJobs")).isEqualTo(2);
        assertThat(summary.get("activeGpuCount")).isEqualTo(2);
        assertThat(summary.get("activeCpuCores")).isEqualTo(4);
    }

    @Test
    void outboxRelayDeliversToWebhookAndTracksDeadLetters() throws Exception {
        JdbcTemplate jdbc = newMigratedJdbc("outbox_relay_" + UUID.randomUUID().toString().replace("-", ""));
        JobRepository repo = new JobRepository(jdbc);
        JobQueueService queue = new JobQueueService(repo, null, new ObjectMapper(), 60, null);

        queue.submit(new JobSubmitRequest(
                UUID.randomUUID(), "lab-outbox", "NOTEBOOK", "python:3.12", 50, false, 1, 1024, 0, null));

        AtomicInteger delivered = new AtomicInteger(0);
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/hook", exchange -> {
            delivered.incrementAndGet();
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();
        try {
            String url = "http://127.0.0.1:" + server.getAddress().getPort() + "/hook";
            OutboxRelayService relay = new OutboxRelayService(
                    jdbc, new ObjectMapper(), true, "WEBHOOK",
                    "", "", "", "", url, 10, 2);

            OutboxRelayService.FlushResult res = relay.flushBatch();
            assertThat(res.published()).isEqualTo(1);
            assertThat(res.failed()).isEqualTo(0);
            assertThat(delivered.get()).isEqualTo(1);

            Map<String, Object> stats = relay.stats();
            assertThat(stats.get("pending")).isEqualTo(0L);
            assertThat(stats.get("published")).isEqualTo(1L);
            assertThat(stats.get("deadLetter")).isEqualTo(0L);
        } finally {
            server.stop(0);
        }

        // Submit another job and point relay at a failing endpoint to verify dead-letter transition
        queue.submit(new JobSubmitRequest(
                UUID.randomUUID(), "lab-dlq", "NOTEBOOK", "python:3.12", 50, false, 1, 1024, 0, null));
        OutboxRelayService failingRelay = new OutboxRelayService(
                jdbc, new ObjectMapper(), true, "WEBHOOK",
                "", "", "", "", "http://127.0.0.1:1/unreachable", 10, 2);
        assertThat(failingRelay.flushBatch().failed()).isEqualTo(1);
        assertThat(failingRelay.flushBatch().failed()).isEqualTo(1);
        assertThat(failingRelay.stats().get("deadLetter")).isEqualTo(1L);
    }
}
