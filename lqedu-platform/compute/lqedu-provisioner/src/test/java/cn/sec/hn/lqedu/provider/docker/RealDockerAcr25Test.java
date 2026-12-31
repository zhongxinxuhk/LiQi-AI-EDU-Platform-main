package cn.sec.hn.lqedu.provider.docker;

import cn.sec.hn.lqedu.provider.Endpoint;
import cn.sec.hn.lqedu.provider.InstanceRef;
import cn.sec.hn.lqedu.provider.LaunchResult;
import cn.sec.hn.lqedu.provider.LaunchSpec;
import cn.sec.hn.lqedu.provider.ProviderHealth;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.condition.EnabledIfSystemProperty;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;

/**
 * ACR-25 真实 Docker 容器实机验收测试：
 * 启动真实 Docker 容器并在 30 秒内就绪 -> 暴露 127.0.0.1 随机端口 -> 直达 /api/status 与 /lab -> 销毁零残留。
 * 运行方式：mvn test -pl compute/lqedu-provisioner -Dtest=RealDockerAcr25Test -Dlqedu.acr25.docker=true
 */
@EnabledIfSystemProperty(named = "lqedu.acr25.docker", matches = "true")
class RealDockerAcr25Test {

    @Test
    @DisplayName("ACR-25：真实 Docker 容器 30s 内拉起就绪、HTTP 代理直达 JupyterLab 并清理销毁无残留")
    void launchExposeAccessAndDestroyRealDockerWorkspaceUnder30s() throws Exception {
        String image = System.getProperty("lqedu.acr25.image", "lqedu-jupyter-acr25:latest");
        DockerCli cli = new DockerCli("docker", Duration.ofSeconds(60));
        DockerComputeProvider provider = new DockerComputeProvider(
                cli, "docker-local", "docker-local", image, "", 1, 512, Duration.ofSeconds(30));

        ProviderHealth health = provider.health();
        assertThat(health.healthy()).as("Docker Engine 应处于健康状态").isTrue();

        UUID attemptId = UUID.randomUUID();
        UUID sessionId = UUID.randomUUID();
        UUID userId = UUID.randomUUID();
        String basePath = "/api/workspaces/" + sessionId + "/proxy/jupyter";

        LaunchResult launched = null;
        long startedAt = System.nanoTime();
        try {
            launched = provider.launch(new LaunchSpec(attemptId, sessionId, userId, "lab-acr25", image, basePath));
            long elapsedMs = (System.nanoTime() - startedAt) / 1_000_000;
            System.out.println("[ACR-25] Real Docker workspace launched & healthy in " + elapsedMs + " ms, container=" + launched.instanceId());
            assertThat(elapsedMs).as("容器冷启动并就绪必须 < 30s").isLessThan(30_000L);

            Endpoint ep = provider.expose(new InstanceRef("DOCKER", launched.instanceId(), attemptId));
            assertThat(ep.host()).isEqualTo("127.0.0.1");
            assertThat(ep.port()).isPositive();

            HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(3)).build();
            HttpResponse<String> statusResp = http.send(
                    HttpRequest.newBuilder(URI.create(ep.baseUrl() + basePath + "/api/status")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(statusResp.statusCode()).isEqualTo(200);
            assertThat(statusResp.body()).contains("kernels");

            HttpResponse<String> labResp = http.send(
                    HttpRequest.newBuilder(URI.create(ep.baseUrl() + basePath + "/lab")).GET().build(),
                    HttpResponse.BodyHandlers.ofString());
            assertThat(labResp.statusCode()).isEqualTo(200);
            assertThat(labResp.body()).contains("JupyterLab Ready");
        } finally {
            if (launched != null) {
                provider.destroy(new InstanceRef("DOCKER", launched.instanceId(), attemptId));
                DockerCli.CommandResult check = cli.execute("ps", "-a", "--filter", "label=lqedu.attempt_id=" + attemptId, "--format", "{{.ID}}");
                assertThat(check.output()).as("销毁后不应有残留容器").isBlank();
            }
        }
    }
}
