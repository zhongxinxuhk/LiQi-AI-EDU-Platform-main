package cn.sec.hn.lqedu.provider.docker;

import cn.sec.hn.lqedu.provider.ComputeProvider;
import cn.sec.hn.lqedu.provider.Endpoint;
import cn.sec.hn.lqedu.provider.ImageRef;
import cn.sec.hn.lqedu.provider.InstanceRef;
import cn.sec.hn.lqedu.provider.LaunchResult;
import cn.sec.hn.lqedu.provider.LaunchSpec;
import cn.sec.hn.lqedu.provider.NodeRef;
import cn.sec.hn.lqedu.provider.NodeSnapshot;
import cn.sec.hn.lqedu.provider.PoolRef;
import cn.sec.hn.lqedu.provider.ProviderException;
import cn.sec.hn.lqedu.provider.ProviderHealth;
import cn.sec.hn.lqedu.provider.ProviderType;
import cn.sec.hn.lqedu.provider.ResourceView;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Primary;
import org.springframework.stereotype.Component;

import java.io.IOException;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.time.Duration;
import java.time.Instant;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;

/**
 * 单机 Docker Provider：用 Docker CLI 拉起隔离的 Jupyter 工作区。
 *
 * <p>容器只绑定 127.0.0.1 的随机端口，外部统一经 provisioner 反向代理访问；
 * 容器带 attempt/session 标签，重复 launch 与 destroy 不会重复创建或报错。
 */
@Primary
@Component
public class DockerComputeProvider implements ComputeProvider {

    private static final String JUPYTER_PORT = "8888/tcp";
    private static final int JUPYTER_CONTAINER_PORT = 8888;

    private final DockerCli docker;
    private final String poolId;
    private final String nodeId;
    private final String image;
    private final String runtime;
    private final int cpuCores;
    private final int memoryMb;
    private final Duration startupTimeout;
    private final HttpClient healthClient;

    public DockerComputeProvider(
            DockerCli docker,
            @Value("${lqedu.provisioner.docker-pool-id:docker-local}") String poolId,
            @Value("${lqedu.provisioner.docker-node-id:docker-local}") String nodeId,
            @Value("${lqedu.provisioner.image:jupyter/base-notebook:latest}") String image,
            @Value("${lqedu.provisioner.runtime:}") String runtime,
            @Value("${lqedu.provisioner.cpu-cores:2}") int cpuCores,
            @Value("${lqedu.provisioner.memory-mb:4096}") int memoryMb,
            @Value("${lqedu.provisioner.startup-timeout:PT30S}") Duration startupTimeout
    ) {
        this.docker = docker;
        this.poolId = poolId;
        this.nodeId = nodeId;
        this.image = image;
        this.runtime = runtime == null ? "" : runtime.trim();
        this.cpuCores = cpuCores;
        this.memoryMb = memoryMb;
        this.startupTimeout = startupTimeout;
        this.healthClient = HttpClient.newBuilder()
                .connectTimeout(Duration.ofSeconds(2))
                .build();
    }

    @Override
    public ProviderType type() {
        return ProviderType.DOCKER;
    }

    @Override
    public ResourceView inventory(PoolRef pool) {
        return new ResourceView(List.of());
    }

    @Override
    public List<NodeSnapshot> nodes() {
        return List.of();
    }

    @Override
    public LaunchResult launch(LaunchSpec spec) {
        if (spec.attemptId() == null || spec.basePath() == null || spec.basePath().isBlank()) {
            throw new ProviderException("供给请求缺少幂等键或代理根路径。");
        }

        String containerId = findContainer(spec.attemptId()).orElse(null);
        if (containerId == null) {
            containerId = createContainer(spec);
        } else if (!isRunning(containerId)) {
            docker.run("start", containerId);
        }

        Endpoint endpoint = expose(new InstanceRef(type().name(), containerId, spec.attemptId()));
        awaitHealthy(new Endpoint(endpoint.scheme(), endpoint.host(), endpoint.port(), spec.basePath()), containerId);
        return new LaunchResult(containerId, nodeId, poolId);
    }

    @Override
    public void stop(InstanceRef ref) {
        String containerId = resolveContainer(ref);
        if (containerId == null) {
            return;
        }
        DockerCli.CommandResult result = docker.execute("stop", "-t", "5", containerId);
        if (result.exitCode() != 0 && !isMissing(result.output())) {
            throw new ProviderException("停止工作区容器失败：" + result.output());
        }
    }

    @Override
    public void destroy(InstanceRef ref) {
        String containerId = resolveContainer(ref);
        if (containerId == null) {
            return;
        }
        DockerCli.CommandResult result = docker.execute("rm", "-f", containerId);
        if (result.exitCode() != 0 && !isMissing(result.output())) {
            throw new ProviderException("销毁工作区容器失败：" + result.output());
        }
    }

    @Override
    public Endpoint expose(InstanceRef ref) {
        String containerId = resolveContainer(ref);
        if (containerId == null) {
            throw new ProviderException("工作区容器不存在。");
        }
        String binding = docker.run("port", containerId, JUPYTER_PORT);
        Optional<PortBinding> parsed = parseBinding(binding);
        if (parsed.isEmpty()) {
            throw new ProviderException("工作区容器没有可用的 Jupyter 端口映射：" + binding);
        }
        PortBinding port = parsed.get();
        return new Endpoint("http", port.host(), port.port(), basePathFor(ref));
    }

    @Override
    public void drain(NodeRef ref) {
        // 单机 Docker provider 没有可排空的集群节点。
    }

    @Override
    public List<ImageRef> images() {
        return List.of(new ImageRef(image, image));
    }

    @Override
    public ProviderHealth health() {
        try {
            String version = docker.run("version", "--format", "{{.Server.Version}}");
            return new ProviderHealth(!version.isBlank(), "Docker Engine " + version);
        } catch (ProviderException error) {
            return new ProviderHealth(false, error.getMessage());
        }
    }

    private String createContainer(LaunchSpec spec) {
        List<String> args = new ArrayList<>();
        args.add("run");
        args.add("-d");
        args.add("--name");
        args.add(containerName(spec.attemptId()));
        args.add("--label");
        args.add("lqedu.managed=true");
        args.add("--label");
        args.add("lqedu.attempt_id=" + spec.attemptId());
        args.add("--label");
        args.add("lqedu.session_id=" + spec.sessionId());
        args.add("--label");
        args.add("lqedu.user_id=" + spec.userId());
        args.add("--label");
        args.add("lqedu.lab_id=" + safeLabel(spec.labId()));
        args.add("--cpus");
        args.add(Integer.toString(cpuCores));
        args.add("--memory");
        args.add(memoryMb + "m");
        args.add("--pids-limit");
        args.add("512");
        args.add("--security-opt");
        args.add("no-new-privileges");
        if (!runtime.isBlank() && !"none".equalsIgnoreCase(runtime)) {
            args.add("--runtime");
            args.add(runtime);
        }
        args.add("--publish");
        args.add("127.0.0.1::" + JUPYTER_CONTAINER_PORT);
        args.add("--env");
        args.add("JUPYTER_ENABLE_LAB=yes");
        args.add(spec.image() == null || spec.image().isBlank() ? image : spec.image());
        args.add("start-notebook.py");
        args.add("--ServerApp.ip=0.0.0.0");
        args.add("--ServerApp.port=" + JUPYTER_CONTAINER_PORT);
        args.add("--ServerApp.allow_remote_access=True");
        args.add("--ServerApp.base_url=" + spec.basePath());
        args.add("--ServerApp.token=");
        args.add("--ServerApp.password=");
        args.add("--ServerApp.disable_check_xsrf=True");
        args.add("--ServerApp.allow_origin=*");
        args.add("--ServerApp.root_dir=/home/jovyan/work");
        try {
            return docker.run(args);
        } catch (ProviderException error) {
            throw new ProviderException("拉起工作区容器失败，请确认镜像已预热且 Docker 可用。", error);
        }
    }

    private void awaitHealthy(Endpoint endpoint, String containerId) {
        URI status = URI.create(endpoint.baseUrl() + endpoint.basePath() + "/api/status");
        Instant deadline = Instant.now().plus(startupTimeout);
        String lastError = "尚未收到 Jupyter 响应";
        while (Instant.now().isBefore(deadline)) {
            if (!isRunning(containerId)) {
                throw new ProviderException("工作区容器启动后立即退出。");
            }
            try {
                HttpRequest request = HttpRequest.newBuilder(status)
                        .timeout(Duration.ofSeconds(2))
                        .GET()
                        .build();
                HttpResponse<Void> response = healthClient.send(request, HttpResponse.BodyHandlers.discarding());
                if (response.statusCode() >= 200 && response.statusCode() < 300) {
                    return;
                }
                lastError = "HTTP " + response.statusCode();
            } catch (IOException error) {
                lastError = error.getClass().getSimpleName();
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new ProviderException("等待工作区就绪被中断。", error);
            }
            try {
                Thread.sleep(300);
            } catch (InterruptedException error) {
                Thread.currentThread().interrupt();
                throw new ProviderException("等待工作区就绪被中断。", error);
            }
        }
        destroy(new InstanceRef(type().name(), containerId, null));
        throw new ProviderException("工作区在 " + startupTimeout.toSeconds() + " 秒内未就绪：" + lastError);
    }

    private Optional<String> findContainer(java.util.UUID attemptId) {
        DockerCli.CommandResult result = docker.execute(
                "ps", "-a",
                "--filter", "label=lqedu.attempt_id=" + attemptId,
                "--format", "{{.ID}}");
        if (result.exitCode() != 0 || result.output().isBlank()) {
            return Optional.empty();
        }
        return result.output().lines().findFirst();
    }

    private String resolveContainer(InstanceRef ref) {
        if (ref == null) {
            return null;
        }
        if (ref.instanceId() != null && !ref.instanceId().isBlank()) {
            return ref.instanceId();
        }
        if (ref.attemptId() == null) {
            return null;
        }
        return findContainer(ref.attemptId()).orElse(null);
    }

    private boolean isRunning(String containerId) {
        DockerCli.CommandResult result = docker.execute(
                "inspect", "--format", "{{.State.Running}}", containerId);
        return result.exitCode() == 0 && "true".equalsIgnoreCase(result.output());
    }

    private static Optional<PortBinding> parseBinding(String binding) {
        for (String line : binding.lines().toList()) {
            int separator = line.lastIndexOf(':');
            if (separator <= 0 || separator == line.length() - 1) {
                continue;
            }
            String host = line.substring(0, separator);
            if (host.startsWith("[")) {
                host = host.substring(1, host.length() - 1);
            }
            if ("0.0.0.0".equals(host) || "::".equals(host)) {
                host = "127.0.0.1";
            }
            try {
                return Optional.of(new PortBinding(host, Integer.parseInt(line.substring(separator + 1))));
            } catch (NumberFormatException ignored) {
                // 继续尝试下一行
            }
        }
        return Optional.empty();
    }

    private static String containerName(java.util.UUID attemptId) {
        return "lqedu-ws-" + attemptId.toString().replace("-", "").substring(0, 20);
    }

    private static String safeLabel(String value) {
        if (value == null) {
            return "";
        }
        return value.replaceAll("[\\r\\n]", "");
    }

    private static String basePathFor(InstanceRef ref) {
        // basePath 由 WorkspaceService 持久化；expose 通过调用方补充，Docker 层只负责端口。
        return "";
    }

    private static boolean isMissing(String output) {
        String lower = output == null ? "" : output.toLowerCase();
        return lower.contains("no such container") || lower.contains("no such object");
    }

    private record PortBinding(String host, int port) {
    }
}
