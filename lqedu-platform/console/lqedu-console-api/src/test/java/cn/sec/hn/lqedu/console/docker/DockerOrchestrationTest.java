package cn.sec.hn.lqedu.console.docker;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.SingleConnectionDataSource;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicInteger;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DockerOrchestrationTest {

    private JdbcTemplate newSqlitePolicyJdbc() {
        SingleConnectionDataSource ds = new SingleConnectionDataSource("jdbc:sqlite::memory:", true);
        JdbcTemplate jdbc = new JdbcTemplate(ds);
        jdbc.execute("""
                CREATE TABLE sys_docker_policy (
                  service_code     TEXT PRIMARY KEY,
                  desired_replicas INTEGER NOT NULL DEFAULT 1,
                  auto_failover    INTEGER NOT NULL DEFAULT 1,
                  lb_strategy      TEXT NOT NULL DEFAULT 'ROUND_ROBIN',
                  updated_at       TEXT NOT NULL
                )
                """);
        return jdbc;
    }

    @Test
    @SuppressWarnings("unchecked")
    void scaleReplaceAutoFailoverAndRetainStoppedContainersWorkEndToEnd() throws Exception {
        List<String> events = new ArrayList<>();
        AtomicInteger spawnSeq = new AtomicInteger(1);

        HttpServer mockDocker = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockDocker.createContext("/info", ex -> {
            byte[] body = "{\"ServerVersion\":\"27.3.1\",\"NCPU\":16,\"MemTotal\":34359738368}"
                    .getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        mockDocker.createContext("/networks", ex -> {
            String path = ex.getRequestURI().getPath();
            if ("POST".equals(ex.getRequestMethod()) && path.endsWith("/disconnect")) {
                events.add("disconnect:" + path);
                ex.sendResponseHeaders(200, -1);
                ex.close();
                return;
            }
            byte[] body = """
                    [
                      {"Name":"forge-ai-lab_lqedu-internal","Driver":"bridge","Internal":true,"Containers":{"a":{},"b":{}}},
                      {"Name":"forge-ai-lab_lqedu-edge","Driver":"bridge","Internal":false,"Containers":{"edge":{}}}
                    ]
                    """.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        mockDocker.createContext("/containers/json", ex -> {
            byte[] body = """
                    [
                      {
                        "Id":"aaa111222333444",
                        "Names":["/forge-ai-lab-gateway-1"],
                        "Image":"forge-gateway:0.1.0",
                        "State":"running",
                        "Status":"Up 2 hours (healthy)",
                        "Labels":{"com.docker.compose.project":"forge-ai-lab","com.docker.compose.service":"gateway","lqedu.tier":"gateway","lqedu.loadbalanced":"true"},
                        "NetworkSettings":{"Networks":{"forge-ai-lab_lqedu-internal":{}}},
                        "Ports":[]
                      },
                      {
                        "Id":"bbb111222333444",
                        "Names":["/forge-ai-lab-gateway-2"],
                        "Image":"forge-gateway:0.1.0",
                        "State":"exited",
                        "Status":"Exited (137) 5 seconds ago",
                        "Labels":{"com.docker.compose.project":"forge-ai-lab","com.docker.compose.service":"gateway","lqedu.tier":"gateway","lqedu.loadbalanced":"true"},
                        "NetworkSettings":{"Networks":{"forge-ai-lab_lqedu-internal":{}}},
                        "Ports":[]
                      },
                      {
                        "Id":"zzz999888777666",
                        "Names":["/unrelated-host-container"],
                        "Image":"nginx:latest",
                        "State":"running",
                        "Status":"Up 5 days",
                        "Labels":{"com.docker.compose.project":"other-app"},
                        "NetworkSettings":{"Networks":{"bridge":{}}},
                        "Ports":[]
                      }
                    ]
                    """.getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        mockDocker.createContext("/containers/", ex -> {
            String method = ex.getRequestMethod();
            String path = ex.getRequestURI().getPath();
            if ("POST".equals(method) && path.equals("/containers/create")) {
                String newId = "new-replica-" + spawnSeq.getAndIncrement();
                events.add("create:" + newId);
                byte[] resp = ("{\"Id\":\"" + newId + "\"}").getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(201, resp.length);
                ex.getResponseBody().write(resp);
                ex.close();
                return;
            }
            if ("GET".equals(method) && path.endsWith("/json")) {
                byte[] resp = """
                        {
                          "RestartCount": 2,
                          "State": {"Status":"exited","Running":false,"OOMKilled":true,"ExitCode":137,"Error":"","StartedAt":"2027-01-01T10:00:00Z","FinishedAt":"2027-01-01T14:54:00Z"},
                          "Config":{"Image":"forge-gateway:0.1.0","Env":["SERVER_PORT=8080"],"Labels":{"com.docker.compose.project":"forge-ai-lab","com.docker.compose.service":"gateway"}},
                          "HostConfig":{"RestartPolicy":{"Name":"unless-stopped"}},
                          "NetworkSettings":{"Networks":{"forge-ai-lab_lqedu-internal":{}}}
                        }
                        """.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, resp.length);
                ex.getResponseBody().write(resp);
                ex.close();
                return;
            }
            if ("POST".equals(method) && (path.endsWith("/start") || path.endsWith("/stop") || path.endsWith("/rename") || path.endsWith("/restart"))) {
                events.add(path);
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }
            if ("DELETE".equals(method)) {
                events.add("delete:" + path);
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }
            if (path.endsWith("/logs")) {
                byte[] line = "2027-01-01T14:55:00Z replica healthy\n".getBytes(StandardCharsets.UTF_8);
                ByteArrayOutputStream framed = new ByteArrayOutputStream();
                framed.write(new byte[]{1, 0, 0, 0, 0, 0, 0, (byte) line.length});
                framed.write(line);
                byte[] payload = framed.toByteArray();
                ex.sendResponseHeaders(200, payload.length);
                ex.getResponseBody().write(payload);
                ex.close();
                return;
            }
            ex.sendResponseHeaders(404, -1);
            ex.close();
        });
        mockDocker.start();
        try {
            JdbcTemplate jdbc = newSqlitePolicyJdbc();
            String url = "http://127.0.0.1:" + mockDocker.getAddress().getPort();
            DockerEngineClient client = new DockerEngineClient(true, "/nonexistent.sock", url);
            DockerOrchestrationService service = new DockerOrchestrationService(
                    client, new AuditService(null), jdbc, "forge-ai-lab", false);

            // 1. Scale gateway -> 3 replicas (persisted in SQLite, NOT .env; spawns 2 new replicas since 1 running)
            Map<String, Object> scaled = service.scaleService("gateway", 3, true, "LEAST_CONN", null);
            assertThat(scaled.get("ok")).isEqualTo(true);
            assertThat((List<String>) scaled.get("createdContainers")).hasSize(2);
            assertThat(service.listPolicies().get("gateway").desiredReplicas()).isEqualTo(3);
            assertThat(service.listPolicies().get("gateway").lbStrategy()).isEqualTo("LEAST_CONN");

            // 2. Auto-failover detects exited container bbb111222333444 -> disconnects & renames retained-* + spawns replacement
            Map<String, Object> failover = service.reconcileAutoFailover(null);
            assertThat(failover.get("recoveredCount")).isEqualTo(1);
            assertThat(events).anyMatch(e -> e.contains("/containers/bbb111222333444/rename"));
            assertThat(events).anyMatch(e -> e.contains("disconnect:/networks/forge-ai-lab_lqedu-internal/disconnect"));

            // 3. Replace running container -> spawns new replica, disconnects & stops & retains old container
            Map<String, Object> replaced = service.replaceContainer("aaa111222333444", "suspected anomaly", null);
            assertThat(replaced.get("ok")).isEqualTo(true);
            assertThat(String.valueOf(replaced.get("retainedOldContainer"))).startsWith("retained-gateway-replaced-");

            // 4. Delete guard: blocks deleting running container (409), allows manual delete of exited container
            assertThatThrownBy(() -> service.deleteContainer("aaa111222333444", null))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(HttpStatus.CONFLICT));
            Map<String, Object> deleted = service.deleteContainer("bbb111222333444", null);
            assertThat(deleted.get("ok")).isEqualTo(true);

            // 5. Security whitelist: unrelated host container rejected with 403
            assertThatThrownBy(() -> service.replaceContainer("zzz999888777666", "test", null))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(HttpStatus.FORBIDDEN));

            // 6. Log frame stripping & diagnostics (OOMKilled + ExitCode=137)
            assertThat(String.valueOf(service.containerLogs("aaa111222333444", 50).get("logs")))
                    .isEqualTo("2027-01-01T14:55:00Z replica healthy\n");
            Map<String, Object> diag = service.containerDiagnostics("bbb111222333444");
            assertThat(diag.get("oomKilled")).isEqualTo(true);
            assertThat(diag.get("exitCode")).isEqualTo(137);
            assertThat(String.valueOf(diag.get("exitHint"))).contains("OOM");
        } finally {
            mockDocker.stop(0);
        }
    }
}
