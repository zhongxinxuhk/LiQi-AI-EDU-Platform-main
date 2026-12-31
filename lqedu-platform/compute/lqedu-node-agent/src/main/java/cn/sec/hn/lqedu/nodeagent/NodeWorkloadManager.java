package cn.sec.hn.lqedu.nodeagent;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.ConcurrentLinkedDeque;
import java.util.concurrent.TimeUnit;

/**
 * 节点工作负载执行器与日志缓冲（TD §4.1 / §6.4 / P6 Demo）。
 *
 * <p>默认按 {@code lqedu.node-agent.runtime-mode} 运行：
 * <ul>
 *   <li>{@code SIMULATED}（默认 Demo / 无 Docker 守护进程环境）：幂等签发隔离工作区实例与可观测日志流；</li>
 *   <li>{@code DOCKER}：调用本机 Docker CLI 拉起与销毁容器。</li>
 * </ul>
 */
@Service
public class NodeWorkloadManager {

    public record LaunchCommand(
            UUID attemptId,
            UUID jobId,
            UUID userId,
            String labId,
            String imageId,
            int cpuCores,
            int memoryMb,
            String basePath) {
    }

    public record WorkloadRecord(
            UUID attemptId,
            UUID jobId,
            String labId,
            String imageId,
            String instanceId,
            String host,
            int port,
            String workspaceUrl,
            String status,
            String mode,
            Instant startedAt,
            Instant updatedAt) {
    }

    private static final int MAX_LOG_LINES = 200;

    private final String runtimeMode;
    private final String dockerCommand;
    private final String advertiseHost;
    private final Map<UUID, WorkloadRecord> workloads = new ConcurrentHashMap<>();
    private final Map<UUID, Deque<String>> logs = new ConcurrentHashMap<>();

    public NodeWorkloadManager(
            @Value("${lqedu.node-agent.runtime-mode:SIMULATED}") String runtimeMode,
            @Value("${lqedu.node-agent.docker-command:docker}") String dockerCommand,
            @Value("${lqedu.node-agent.advertise-host:127.0.0.1}") String advertiseHost) {
        this.runtimeMode = runtimeMode == null ? "SIMULATED" : runtimeMode.trim().toUpperCase();
        this.dockerCommand = dockerCommand;
        this.advertiseHost = advertiseHost;
    }

    /**
     * 幂等启动：相同 attemptId 重复下发直接返回既有实例，不重复创建容器。
     */
    public WorkloadRecord launch(LaunchCommand command) {
        if (command == null || command.attemptId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "attemptId 不能为空。");
        }
        if (command.imageId() == null || command.imageId().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "镜像名称不能为空。");
        }
        WorkloadRecord existing = workloads.get(command.attemptId());
        if (existing != null && "RUNNING".equals(existing.status())) {
            appendLog(command.attemptId(), "幂等重入：实例 " + existing.instanceId() + " 已处于 RUNNING 状态");
            return existing;
        }

        Instant now = Instant.now();
        String basePath = (command.basePath() == null || command.basePath().isBlank())
                ? "/api/workspaces/" + command.attemptId() + "/jupyter"
                : command.basePath().trim();

        String instanceId;
        int port;
        if ("DOCKER".equals(runtimeMode)) {
            instanceId = launchDockerContainer(command, basePath);
            port = resolveDockerPort(instanceId);
        } else {
            instanceId = "sim-" + command.attemptId().toString().substring(0, 12);
            port = 18000 + Math.floorMod(command.attemptId().hashCode(), 10000);
            appendLog(command.attemptId(),
                    "[SIMULATED] 拉起实验容器 image=" + command.imageId()
                            + " cpu=" + Math.max(1, command.cpuCores())
                            + " mem=" + Math.max(512, command.memoryMb()) + "MB");
            appendLog(command.attemptId(),
                    "[SIMULATED] Jupyter 内核就绪 endpoint=http://" + advertiseHost + ":" + port + basePath + "/lab");
        }

        WorkloadRecord record = new WorkloadRecord(
                command.attemptId(),
                command.jobId(),
                command.labId(),
                command.imageId().trim(),
                instanceId,
                advertiseHost,
                port,
                basePath + "/lab",
                "RUNNING",
                runtimeMode,
                now,
                now);
        workloads.put(command.attemptId(), record);
        return record;
    }

    /**
     * 幂等停止/销毁：实例不存在或已停止同样成功返回。
     */
    public Map<String, Object> destroy(UUID attemptId) {
        WorkloadRecord existing = workloads.get(attemptId);
        if (existing == null) {
            return Map.of("attemptId", attemptId, "status", "STOPPED", "existed", false);
        }
        if ("DOCKER".equals(existing.mode()) && existing.instanceId() != null) {
            destroyDockerContainer(existing.instanceId());
        }
        appendLog(attemptId, "实例 " + existing.instanceId() + " 已停止并释放资源");
        WorkloadRecord stopped = new WorkloadRecord(
                existing.attemptId(),
                existing.jobId(),
                existing.labId(),
                existing.imageId(),
                existing.instanceId(),
                existing.host(),
                existing.port(),
                existing.workspaceUrl(),
                "STOPPED",
                existing.mode(),
                existing.startedAt(),
                Instant.now());
        workloads.put(attemptId, stopped);
        Map<String, Object> res = new LinkedHashMap<>();
        res.put("attemptId", attemptId);
        res.put("instanceId", existing.instanceId());
        res.put("status", "STOPPED");
        res.put("existed", true);
        return res;
    }

    public List<WorkloadRecord> list() {
        return workloads.values().stream()
                .sorted(Comparator.comparing(WorkloadRecord::startedAt).reversed())
                .toList();
    }

    public WorkloadRecord get(UUID attemptId) {
        WorkloadRecord record = workloads.get(attemptId);
        if (record == null) {
            throw new ApiException(HttpStatus.NOT_FOUND, "工作负载不存在：" + attemptId);
        }
        return record;
    }

    public List<String> logs(UUID attemptId, int tail) {
        Deque<String> queue = logs.get(attemptId);
        if (queue == null) {
            return List.of();
        }
        List<String> all = new ArrayList<>(queue);
        int limit = Math.max(1, Math.min(tail, MAX_LOG_LINES));
        return all.size() <= limit ? all : all.subList(all.size() - limit, all.size());
    }

    /**
     * Agent 启动后自动扫描宿主机存活的受管容器并重新纳入内存追踪，避免进程重启丢失句柄。
     */
    @EventListener(ApplicationReadyEvent.class)
    public void reconcileOnStartup() {
        if ("DOCKER".equals(runtimeMode)) {
            reconcileRunningContainers();
        }
    }

    public int reconcileRunningContainers() {
        if (!"DOCKER".equals(runtimeMode)) {
            return 0;
        }
        try {
            String out = exec(List.of(
                    dockerCommand, "ps",
                    "--filter", "label=lqedu.managed=true",
                    "--format", "{{.ID}}|{{.Image}}|{{.Label \"lqedu.attempt-id\"}}|{{.Label \"lqedu.job-id\"}}|{{.Label \"lqedu.lab-id\"}}"
            ), 10);
            return adoptReconciledLines(out);
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    int adoptReconciledLines(String dockerPsOutput) {
        if (dockerPsOutput == null || dockerPsOutput.isBlank()) {
            return 0;
        }
        int adopted = 0;
        Instant now = Instant.now();
        for (String rawLine : dockerPsOutput.lines().toList()) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split("\\|", -1);
            if (parts.length < 5 || parts[2].isBlank()) continue;
            try {
                String containerId = parts[0].trim();
                String image = parts[1].trim();
                UUID attemptId = UUID.fromString(parts[2].trim());
                UUID jobId = parts[3].isBlank() ? null : UUID.fromString(parts[3].trim());
                String labId = parts[4].trim();
                if (workloads.containsKey(attemptId)) {
                    continue;
                }
                int port = "DOCKER".equals(runtimeMode) ? safeResolveDockerPort(containerId) : 0;
                String basePath = "/api/workspaces/" + attemptId + "/jupyter";
                workloads.put(attemptId, new WorkloadRecord(
                        attemptId, jobId, labId, image, containerId, advertiseHost, port,
                        "http://" + advertiseHost + ":" + port + basePath + "/lab",
                        "RUNNING", "DOCKER", now, now
                ));
                appendLog(attemptId, "[RECONCILE] 重新接管存活容器 containerId=" + containerId);
                adopted++;
            } catch (IllegalArgumentException ignored) {
                // skip malformed label rows
            }
        }
        return adopted;
    }

    private int safeResolveDockerPort(String containerId) {
        try {
            return resolveDockerPort(containerId);
        } catch (RuntimeException ignored) {
            return 0;
        }
    }

    private void appendLog(UUID attemptId, String line) {
        Deque<String> queue = logs.computeIfAbsent(attemptId, ignored -> new ConcurrentLinkedDeque<>());
        queue.addLast(Instant.now() + " " + line);
        while (queue.size() > MAX_LOG_LINES) {
            queue.pollFirst();
        }
    }

    private String launchDockerContainer(LaunchCommand command, String basePath) {
        String name = "lqedu-agent-" + command.attemptId().toString().substring(0, 12);
        List<String> args = List.of(
                dockerCommand, "run", "-d", "--rm",
                "--name", name,
                "--label", "lqedu.managed=true",
                "--label", "lqedu.attempt-id=" + command.attemptId(),
                "--label", "lqedu.job-id=" + (command.jobId() == null ? "" : command.jobId()),
                "--label", "lqedu.lab-id=" + (command.labId() == null ? "" : command.labId()),
                "-p", "127.0.0.1::8888",
                "--cpus", String.valueOf(Math.max(1, command.cpuCores())),
                "--memory", Math.max(512, command.memoryMb()) + "m",
                command.imageId().trim(),
                "start-notebook.sh",
                "--ServerApp.token=",
                "--ServerApp.base_url=" + basePath);
        String out = exec(args, 20);
        appendLog(command.attemptId(), "[DOCKER] container started: " + name);
        return out.isBlank() ? name : out.lines().findFirst().orElse(name).trim();
    }

    private int resolveDockerPort(String containerId) {
        String out = exec(List.of(dockerCommand, "port", containerId, "8888/tcp"), 10);
        String line = out.lines().findFirst().orElse("").trim();
        int idx = line.lastIndexOf(':');
        if (idx < 0) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "无法解析容器端口：" + line);
        }
        return Integer.parseInt(line.substring(idx + 1).trim());
    }

    private void destroyDockerContainer(String containerId) {
        try {
            exec(List.of(dockerCommand, "rm", "-f", containerId), 15);
        } catch (RuntimeException ignored) {
            // 幂等销毁，容器已退出则忽略
        }
    }

    private String exec(List<String> cmd, int timeoutSeconds) {
        try {
            Process proc = new ProcessBuilder(cmd).redirectErrorStream(true).start();
            StringBuilder out = new StringBuilder();
            try (BufferedReader reader = new BufferedReader(
                    new InputStreamReader(proc.getInputStream(), StandardCharsets.UTF_8))) {
                String line;
                while ((line = reader.readLine()) != null) {
                    out.append(line).append('\n');
                }
            }
            if (!proc.waitFor(timeoutSeconds, TimeUnit.SECONDS)) {
                proc.destroyForcibly();
                throw new ApiException(HttpStatus.GATEWAY_TIMEOUT, "节点执行命令超时");
            }
            if (proc.exitValue() != 0) {
                throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "节点执行失败：" + out.toString().trim());
            }
            return out.toString().trim();
        } catch (ApiException e) {
            throw e;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "节点执行异常：" + e.getMessage());
        }
    }
}
