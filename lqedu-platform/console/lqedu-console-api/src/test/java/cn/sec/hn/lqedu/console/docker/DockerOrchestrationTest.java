package cn.sec.hn.lqedu.console.docker;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;
import org.springframework.http.HttpStatus;

import java.io.ByteArrayOutputStream;
import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

class DockerOrchestrationTest {

    @Test
    @SuppressWarnings("unchecked")
    void aggregatesLoadBalancedReplicasEnforcesWhitelistAndStreamsLogs() throws Exception {
        AtomicReference<String> lastAction = new AtomicReference<>();

        HttpServer mockDocker = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        mockDocker.createContext("/info", ex -> {
            byte[] body = "{\"ServerVersion\":\"27.3.1\",\"NCPU\":8,\"MemTotal\":17179869184}"
                    .getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, body.length);
            ex.getResponseBody().write(body);
            ex.close();
        });
        mockDocker.createContext("/networks", ex -> {
            byte[] body = """
                    [
                      {"Name":"forge-ai-lab_lqedu-internal","Driver":"bridge","Internal":true,"Containers":{"a":{},"b":{}}},
                      {"Name":"forge-ai-lab_lqedu-edge","Driver":"bridge","Internal":false,"Containers":{"edge":{}}},
                      {"Name":"bridge","Driver":"bridge","Internal":false,"Containers":{}}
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
                        "State":"running",
                        "Status":"Up 2 hours (healthy)",
                        "Labels":{"com.docker.compose.project":"forge-ai-lab","com.docker.compose.service":"gateway","lqedu.tier":"gateway","lqedu.loadbalanced":"true"},
                        "NetworkSettings":{"Networks":{"forge-ai-lab_lqedu-internal":{}}},
                        "Ports":[]
                      },
                      {
                        "Id":"ccc111222333444",
                        "Names":["/forge-ai-lab-console-api-1"],
                        "Image":"forge-console-api:0.1.0",
                        "State":"running",
                        "Status":"Up 2 hours (healthy)",
                        "Labels":{"com.docker.compose.project":"forge-ai-lab","com.docker.compose.service":"console-api","lqedu.tier":"control-plane"},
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
            String path = ex.getRequestURI().getPath();
            if (path.endsWith("/restart")) {
                lastAction.set("restart:" + path);
                ex.sendResponseHeaders(204, -1);
                ex.close();
                return;
            }
            if (path.endsWith("/logs")) {
                byte[] line = "2027-01-01T14:40:00Z gateway replica ready\n".getBytes(StandardCharsets.UTF_8);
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
            String url = "http://127.0.0.1:" + mockDocker.getAddress().getPort();
            DockerEngineClient client = new DockerEngineClient(true, "/nonexistent.sock", url);
            AuditService noopAudit = new AuditService(null);
            DockerOrchestrationService service = new DockerOrchestrationService(client, noopAudit, "forge-ai-lab");

            Map<String, Object> overview = service.overview();
            assertThat(overview.get("connected")).isEqualTo(true);
            assertThat(overview.get("managedContainerCount")).isEqualTo(3);
            assertThat(overview.get("loadBalancedServiceCount")).isEqualTo(1L);

            List<Map<String, Object>> services = (List<Map<String, Object>>) overview.get("services");
            Map<String, Object> gw = services.stream()
                    .filter(s -> "gateway".equals(s.get("service"))).findFirst().orElseThrow();
            assertThat(gw.get("totalReplicas")).isEqualTo(2);
            assertThat(gw.get("runningReplicas")).isEqualTo(2L);
            assertThat(gw.get("loadBalanced")).isEqualTo(true);

            // Unrelated host container is blocked with 403
            assertThatThrownBy(() -> service.restartContainer("zzz999888777666", null))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(HttpStatus.FORBIDDEN));

            // Self-stopping console-api is blocked with 409
            assertThatThrownBy(() -> service.stopContainer("ccc111222333444", null))
                    .isInstanceOf(ApiException.class)
                    .satisfies(e -> assertThat(((ApiException) e).status()).isEqualTo(HttpStatus.CONFLICT));

            // Managed container restart & log stripping succeed
            Map<String, Object> restarted = service.restartContainer("aaa111222333444", null);
            assertThat(restarted.get("ok")).isEqualTo(true);
            assertThat(lastAction.get()).contains("aaa111222333444/restart");

            Map<String, Object> logs = service.containerLogs("aaa111222333444", 50);
            assertThat(String.valueOf(logs.get("logs"))).isEqualTo("2027-01-01T14:40:00Z gateway replica ready\n");
        } finally {
            mockDocker.stop(0);
        }
    }
}
