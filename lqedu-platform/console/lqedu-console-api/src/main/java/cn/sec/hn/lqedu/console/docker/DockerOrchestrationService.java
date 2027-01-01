package cn.sec.hn.lqedu.console.docker;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.mq.LqeduRabbitPublisher;
import cn.sec.hn.lqedu.common.mq.MqTopologyStandard;
import cn.sec.hn.lqedu.console.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 宿主机基座 · Docker 集群编排、负载均衡扩缩容与秒级故障顶替服务：
 * 1) 期望副本数与自动顶替策略持久化在基座 SQLite（sys_docker_policy），绝不回写宿主机 .env；
 * 2) 当受管容器主动或被动停止时，自动启动全新副本顶替（秒级切换 + 实时注册心跳入 LB 池），
 *    同时断开停止容器的业务网络并重命名保留（retained-*），等待运维人工提取日志或手动删除；
 * 3) 强项目白名单隔离：仅允许操控本平台受管容器，禁止越权触碰宿主机无关容器。
 */
@Service
public class DockerOrchestrationService {

    private static final Logger log = LoggerFactory.getLogger(DockerOrchestrationService.class);
    private static final Set<String> VALID_LB_STRATEGIES = Set.of("ROUND_ROBIN", "LEAST_CONN", "IP_HASH");

    public record DockerServicePolicy(
            String serviceCode,
            int desiredReplicas,
            boolean autoFailover,
            String lbStrategy,
            String updatedAt
    ) {}

    private final DockerEngineClient client;
    private final AuditService audit;
    private final JdbcTemplate jdbc;
    private final LqeduRabbitPublisher rabbitPublisher;
    private final DockerServiceDiscoveryService discoveryService;
    private final String composeProject;
    private final boolean autoReconcileEnabled;

    public DockerOrchestrationService(DockerEngineClient client, AuditService audit, String composeProject) {
        this(client, audit, null, null, null, composeProject, false);
    }

    public DockerOrchestrationService(
            DockerEngineClient client,
            AuditService audit,
            JdbcTemplate jdbc,
            String composeProject,
            boolean autoReconcileEnabled
    ) {
        this(client, audit, jdbc, null, null, composeProject, autoReconcileEnabled);
    }

    @Autowired
    public DockerOrchestrationService(
            DockerEngineClient client,
            AuditService audit,
            JdbcTemplate jdbc,
            LqeduRabbitPublisher rabbitPublisher,
            @Autowired(required = false) DockerServiceDiscoveryService discoveryService,
            @Value("${lqedu.docker.compose-project:${LQEDU_DOCKER_COMPOSE_PROJECT:forge-ai-lab}}") String composeProject,
            @Value("${lqedu.docker.auto-reconcile:${LQEDU_DOCKER_AUTO_RECONCILE:true}}") boolean autoReconcileEnabled
    ) {
        this.client = client;
        this.audit = audit;
        this.jdbc = jdbc;
        this.rabbitPublisher = rabbitPublisher;
        this.discoveryService = discoveryService;
        this.composeProject = (composeProject == null || composeProject.isBlank()) ? "forge-ai-lab" : composeProject.trim();
        this.autoReconcileEnabled = autoReconcileEnabled;
    }

    public Map<String, DockerServicePolicy> listPolicies() {
        Map<String, DockerServicePolicy> result = new LinkedHashMap<>();
        if (jdbc == null) {
            return result;
        }
        try {
            jdbc.query("""
                    SELECT service_code, desired_replicas, auto_failover, lb_strategy, updated_at
                      FROM sys_docker_policy
                     ORDER BY service_code
                    """, rs -> {
                String code = rs.getString("service_code");
                result.put(code, new DockerServicePolicy(
                        code,
                        rs.getInt("desired_replicas"),
                        rs.getInt("auto_failover") == 1,
                        rs.getString("lb_strategy"),
                        rs.getString("updated_at")
                ));
            });
        } catch (Exception ex) {
            log.debug("读取 sys_docker_policy 跳过: {}", ex.getMessage());
        }
        return result;
    }

    public DockerServicePolicy upsertPolicy(String serviceCode, int desiredReplicas, boolean autoFailover, String lbStrategy) {
        if (serviceCode == null || serviceCode.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "服务编码不能为空。");
        }
        String code = serviceCode.trim().toLowerCase(Locale.ROOT);
        int replicas = Math.max(1, Math.min(desiredReplicas, 16));
        String strategy = (lbStrategy == null || lbStrategy.isBlank())
                ? "ROUND_ROBIN" : lbStrategy.trim().toUpperCase(Locale.ROOT);
        if (!VALID_LB_STRATEGIES.contains(strategy)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "不支持的负载均衡策略：" + strategy);
        }
        String now = Instant.now().toString();
        if (jdbc != null) {
            jdbc.update("""
                    INSERT INTO sys_docker_policy(service_code, desired_replicas, auto_failover, lb_strategy, updated_at)
                    VALUES (?, ?, ?, ?, ?)
                    ON CONFLICT(service_code) DO UPDATE SET
                        desired_replicas = excluded.desired_replicas,
                        auto_failover = excluded.auto_failover,
                        lb_strategy = excluded.lb_strategy,
                        updated_at = excluded.updated_at
                    """, code, replicas, autoFailover ? 1 : 0, strategy, now);
        }
        return new DockerServicePolicy(code, replicas, autoFailover, strategy, now);
    }

    public Map<String, Object> overview() {
        Map<String, DockerServicePolicy> policies = listPolicies();
        Map<String, Object> hostCompat = new LinkedHashMap<>(HostOsCompatibility.detectLocalHost());
        hostCompat.putAll(client.runtimeDiagnostics());

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", client.isEnabled());
        out.put("endpoint", client.endpointDescriptor());
        out.put("composeProject", composeProject);
        out.put("hostCompatibility", hostCompat);
        out.put("policies", new ArrayList<>(policies.values()));

        if (!client.isEnabled()) {
            out.put("connected", false);
            out.put("message", "基座 Docker 编排控制未启用（LQEDU_DOCKER_CONTROL_ENABLED=false）");
            out.put("services", List.of());
            out.put("containers", List.of());
            out.put("networks", List.of());
            return out;
        }

        try {
            Map<String, Object> info = client.info();
            List<Map<String, Object>> allContainers = client.listContainers();
            List<Map<String, Object>> allNetworks = client.listNetworks();

            List<Map<String, Object>> managedContainers = new ArrayList<>();
            for (Map<String, Object> raw : allContainers) {
                if (isManagedContainer(raw)) {
                    managedContainers.add(normalizeContainer(raw));
                }
            }
            managedContainers.sort(Comparator.comparing(c -> String.valueOf(c.getOrDefault("service", ""))));

            List<Map<String, Object>> serviceGroups = aggregateServices(managedContainers, policies);
            List<Map<String, Object>> managedNetworks = filterNetworks(allNetworks);

            long running = managedContainers.stream().filter(c -> "running".equals(c.get("state"))).count();
            long retainedStopped = managedContainers.stream().filter(c -> !"running".equals(c.get("state"))).count();
            long lbServices = serviceGroups.stream().filter(s -> Boolean.TRUE.equals(s.get("loadBalanced"))).count();

            out.put("connected", true);
            out.put("engineVersion", info.getOrDefault("ServerVersion", "unknown"));
            out.put("hostCpus", info.getOrDefault("NCPU", 0));
            out.put("hostMemoryBytes", info.getOrDefault("MemTotal", 0L));
            // 刷新协商后的运行时诊断信息（含真实 Server API 版本与平台名）
            hostCompat.putAll(client.runtimeDiagnostics());
            out.put("hostCompatibility", hostCompat);
            out.put("managedContainerCount", managedContainers.size());
            out.put("runningContainerCount", running);
            out.put("retainedStoppedCount", retainedStopped);
            out.put("serviceCount", serviceGroups.size());
            out.put("loadBalancedServiceCount", lbServices);
            out.put("services", serviceGroups);
            out.put("containers", managedContainers);
            out.put("networks", managedNetworks);
            return out;
        } catch (IOException ex) {
            out.put("connected", false);
            out.put("message", "未连接到宿主机 Docker Engine：" + ex.getMessage());
            out.put("services", List.of());
            out.put("containers", List.of());
            out.put("networks", List.of());
            return out;
        }
    }

    /**
     * 在基座「服务项」中调整期望副本数、负载均衡策略与自动顶替开关：
     * 策略落库至基座 SQLite，并立即在同宿主机 Docker 克隆新增或优雅下线多余副本。
     */
    public Map<String, Object> scaleService(
            String serviceCode,
            int desiredReplicas,
            Boolean autoFailover,
            String lbStrategy,
            HttpServletRequest req
    ) {
        if ("console-api".equalsIgnoreCase(serviceCode)) {
            throw new ApiException(HttpStatus.CONFLICT, "基座运行在宿主机，不通过容器副本扩缩容。");
        }
        Map<String, DockerServicePolicy> existingPolicies = listPolicies();
        DockerServicePolicy prev = existingPolicies.get(serviceCode.trim().toLowerCase(Locale.ROOT));
        boolean effectiveFailover = autoFailover != null ? autoFailover : (prev == null || prev.autoFailover());
        String effectiveStrategy = (lbStrategy != null && !lbStrategy.isBlank())
                ? lbStrategy : (prev != null ? prev.lbStrategy() : "ROUND_ROBIN");

        DockerServicePolicy saved = upsertPolicy(serviceCode, desiredReplicas, effectiveFailover, effectiveStrategy);

        List<String> created = new ArrayList<>();
        List<String> stopped = new ArrayList<>();
        if (client.isEnabled() && client.isSocketAvailable()) {
            try {
                List<Map<String, Object>> svcContainers = findManagedServiceContainers(saved.serviceCode());
                List<Map<String, Object>> runningList = svcContainers.stream()
                        .filter(c -> "running".equals(c.get("state")))
                        .toList();

                int currentRunning = runningList.size();
                if (currentRunning < saved.desiredReplicas()) {
                    if (svcContainers.isEmpty()) {
                        throw new ApiException(HttpStatus.PRECONDITION_FAILED,
                                "宿主机 Docker 中尚未存在服务「" + saved.serviceCode() + "」的基准容器，请先用 docker compose up -d 拉起首个基准实例。");
                    }
                    Map<String, Object> template = !runningList.isEmpty() ? runningList.get(0) : svcContainers.get(0);
                    int toAdd = saved.desiredReplicas() - currentRunning;
                    for (int i = 0; i < toAdd; i++) {
                        created.add(cloneAndStartFromTemplate(String.valueOf(template.get("id")), saved.serviceCode(), "scale"));
                    }
                } else if (currentRunning > saved.desiredReplicas()) {
                    int toStop = currentRunning - saved.desiredReplicas();
                    for (int i = 0; i < toStop; i++) {
                        Map<String, Object> victim = runningList.get(runningList.size() - 1 - i);
                        String vid = String.valueOf(victim.get("id"));
                        disconnectBusinessNetworks(victim);
                        client.stopContainer(vid, 20);
                        renameAsRetained(victim, "scaledown");
                        stopped.add(String.valueOf(victim.get("name")));
                    }
                }
            } catch (ApiException ex) {
                throw ex;
            } catch (IOException ex) {
                throw new ApiException(HttpStatus.BAD_GATEWAY, "执行 Docker 扩缩容失败：" + ex.getMessage());
            }
        }

        if (discoveryService != null) {
            discoveryService.syncFromContainersQuietly();
        }
        audit.record(req, "docker.service.scale", "docker_service", saved.serviceCode(),
                prev, Map.of("policy", saved, "created", created, "stoppedRetained", stopped));
        Map<String, Object> resp = new LinkedHashMap<>();
        resp.put("ok", true);
        resp.put("service", saved.serviceCode());
        resp.put("policy", saved);
        resp.put("createdContainers", created);
        resp.put("stoppedRetainedContainers", stopped);
        return resp;
    }

    /**
     * 零停机替换容器：先按不可变镜像启动全新副本顶替进入负载均衡，再将旧容器断网停止并保留（等待人工提取或删除）。
     */
    public Map<String, Object> replaceContainer(String containerId, String reason, HttpServletRequest req) {
        Map<String, Object> target = requireManagedContainer(containerId);
        String service = String.valueOf(target.getOrDefault("service", ""));
        if ("console-api".equalsIgnoreCase(service)) {
            throw new ApiException(HttpStatus.CONFLICT, "禁止通过容器替换接口操控基座自身。");
        }
        try {
            String newId = cloneAndStartFromTemplate(String.valueOf(target.get("id")), service, "replace");
            disconnectBusinessNetworks(target);
            if ("running".equals(target.get("state"))) {
                client.stopContainer(String.valueOf(target.get("id")), 15);
            }
            String retainedName = renameAsRetained(target, "replaced");
            if (discoveryService != null) {
                discoveryService.syncFromContainersQuietly();
            }
            audit.record(req, "docker.container.replace", "docker_container",
                    String.valueOf(target.get("name")),
                    Map.of("oldId", target.get("shortId"), "reason", reason == null ? "" : reason),
                    Map.of("newContainerId", newId, "retainedOldName", retainedName));
            return Map.of(
                    "ok", true,
                    "service", service,
                    "replacementContainerId", newId,
                    "retainedOldContainer", retainedName
            );
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "容器替换失败：" + ex.getMessage());
        }
    }

    /**
     * 人工彻底删除已停止/保留的旧容器（拒绝删除仍在运行中的容器）。
     */
    public Map<String, Object> deleteContainer(String containerId, HttpServletRequest req) {
        Map<String, Object> target = requireManagedContainer(containerId);
        if ("running".equals(target.get("state"))) {
            throw new ApiException(HttpStatus.CONFLICT, "容器仍在运行中，请先停止或执行替换后再删除。");
        }
        try {
            client.removeContainer(String.valueOf(target.get("id")), false);
            audit.record(req, "docker.container.delete", "docker_container",
                    String.valueOf(target.get("name")), target, Map.of("deleted", true));
            return Map.of("ok", true, "deleted", target.get("name"));
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "删除容器失败：" + ex.getMessage());
        }
    }

    /**
     * 定时自动故障顶替巡检：
     * 发现受管容器主动或被动停止导致运行副本不足期望值时，
     * 自动保留并隔离旧容器（重命名为 retained-* 等待人工提取或删除），并秒级克隆启动新副本顶上去！
     */
    @Scheduled(fixedDelayString = "${lqedu.docker.reconcile-ms:10000}",
            initialDelayString = "${lqedu.docker.reconcile-initial-delay-ms:15000}")
    public void scheduledAutoFailover() {
        if (!autoReconcileEnabled || !client.isEnabled() || !client.isSocketAvailable()) {
            return;
        }
        try {
            Map<String, Object> res = reconcileAutoFailover(null);
            int recovered = (int) res.getOrDefault("recoveredCount", 0);
            if (recovered > 0) {
                log.warn("自动故障顶替已启动 {} 个新副本并保留故障旧容器", recovered);
            }
        } catch (Exception ex) {
            log.debug("Docker 自动顶替巡检跳过: {}", ex.getMessage());
        }
    }

    public Map<String, Object> reconcileAutoFailover(HttpServletRequest req) {
        if (!client.isEnabled() || !client.isSocketAvailable()) {
            return Map.of("ok", false, "recoveredCount", 0, "message", "Docker Engine 未连接");
        }
        Map<String, DockerServicePolicy> policies = listPolicies();
        List<Map<String, Object>> actions = new ArrayList<>();
        try {
            List<Map<String, Object>> allContainers = client.listContainers();
            Map<String, List<Map<String, Object>>> byService = new LinkedHashMap<>();
            for (Map<String, Object> raw : allContainers) {
                if (isManagedContainer(raw)) {
                    Map<String, Object> norm = normalizeContainer(raw);
                    byService.computeIfAbsent(String.valueOf(norm.get("service")), k -> new ArrayList<>()).add(norm);
                }
            }

            for (Map.Entry<String, List<Map<String, Object>>> entry : byService.entrySet()) {
                String svc = entry.getKey();
                if ("console-api".equalsIgnoreCase(svc) || "edge-lb".equalsIgnoreCase(svc)) {
                    continue;
                }
                DockerServicePolicy policy = policies.get(svc);
                if (policy == null || !policy.autoFailover()) {
                    continue;
                }
                List<Map<String, Object>> list = entry.getValue();
                // Compose 正在按 depends_on 顺序拉起（created）或容器正在重启（restarting）时绝不误判为故障
                boolean hasInFlight = list.stream().anyMatch(c -> {
                    String st = String.valueOf(c.getOrDefault("state", "")).toLowerCase(Locale.ROOT);
                    return "created".equals(st) || "restarting".equals(st);
                });
                if (hasInFlight) {
                    continue;
                }
                List<Map<String, Object>> running = list.stream()
                        .filter(c -> "running".equalsIgnoreCase(String.valueOf(c.get("state"))))
                        .toList();
                if (running.size() >= policy.desiredReplicas()) {
                    continue;
                }

                // 仅对真正停止（exited / dead）的容器触发断网保留与秒级顶替，绝不干扰 created/paused 容器
                List<Map<String, Object>> stoppedList = list.stream()
                        .filter(c -> {
                            String st = String.valueOf(c.getOrDefault("state", "")).toLowerCase(Locale.ROOT);
                            return "exited".equals(st) || "dead".equals(st);
                        })
                        .toList();
                if (stoppedList.isEmpty()) {
                    continue;
                }

                // 1. 将新停止（尚未标记 retained-）的故障容器断网并重命名保留，等待人工提取或删除
                List<String> newlyRetained = new ArrayList<>();
                for (Map<String, Object> stopped : stoppedList) {
                    if (!String.valueOf(stopped.get("name")).startsWith("retained-")) {
                        disconnectBusinessNetworks(stopped);
                        newlyRetained.add(renameAsRetained(stopped, "stopped"));
                    }
                }

                // 2. 秒级克隆启动新副本补足期望副本数
                Map<String, Object> template = !running.isEmpty() ? running.get(0) : stoppedList.get(0);
                int deficit = policy.desiredReplicas() - running.size();
                List<String> spawned = new ArrayList<>();
                for (int i = 0; i < deficit; i++) {
                    spawned.add(cloneAndStartFromTemplate(String.valueOf(template.get("id")), svc, "failover"));
                }

                Map<String, Object> item = Map.of(
                        "service", svc,
                        "desiredReplicas", policy.desiredReplicas(),
                        "spawnedContainers", spawned,
                        "retainedStoppedContainers", newlyRetained
                );
                actions.add(item);
                audit.record(req, "docker.autofailover.recovered", "docker_service", svc,
                        Map.of("runningBefore", running.size()), item);
                recordFailoverAlertEvent(svc, spawned, newlyRetained);
                if (rabbitPublisher != null && rabbitPublisher.isEnabled()) {
                    rabbitPublisher.publish(MqTopologyStandard.RK_CONSOLE_DOCKER_FAILOVER, null, item);
                }
            }
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "执行自动顶替巡检失败：" + ex.getMessage());
        }

        if (!actions.isEmpty() && discoveryService != null) {
            discoveryService.syncFromContainersQuietly();
        }
        return Map.of("ok", true, "recoveredCount", actions.size(), "actions", actions);
    }

    public Map<String, Object> startContainer(String containerId, HttpServletRequest req) {
        Map<String, Object> target = requireManagedContainer(containerId);
        try {
            client.startContainer(String.valueOf(target.get("id")));
            audit.record(req, "docker.container.start", "docker_container",
                    String.valueOf(target.get("name")), Map.of("state", target.get("state")), Map.of("action", "start"));
            return Map.of("ok", true, "action", "start", "container", target.get("name"));
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
    }

    public Map<String, Object> stopContainer(String containerId, HttpServletRequest req) {
        Map<String, Object> target = requireManagedContainer(containerId);
        String service = String.valueOf(target.getOrDefault("service", ""));
        if ("console-api".equalsIgnoreCase(service)) {
            throw new ApiException(HttpStatus.CONFLICT, "禁止通过基座接口直接停止基座自身（console-api）。");
        }
        try {
            client.stopContainer(String.valueOf(target.get("id")), 15);
            audit.record(req, "docker.container.stop", "docker_container",
                    String.valueOf(target.get("name")), Map.of("state", target.get("state")), Map.of("action", "stop"));
            return Map.of("ok", true, "action", "stop", "container", target.get("name"));
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
    }

    public Map<String, Object> restartContainer(String containerId, HttpServletRequest req) {
        Map<String, Object> target = requireManagedContainer(containerId);
        try {
            client.restartContainer(String.valueOf(target.get("id")), 15);
            audit.record(req, "docker.container.restart", "docker_container",
                    String.valueOf(target.get("name")), Map.of("state", target.get("state")), Map.of("action", "restart"));
            return Map.of("ok", true, "action", "restart", "container", target.get("name"));
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
    }

    public Map<String, Object> containerLogs(String containerId, int tail) {
        Map<String, Object> target = requireManagedContainer(containerId);
        try {
            String logs = client.containerLogs(String.valueOf(target.get("id")), tail);
            return Map.of(
                    "containerId", target.get("shortId"),
                    "name", target.get("name"),
                    "service", target.get("service"),
                    "tail", tail,
                    "logs", logs
            );
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, ex.getMessage());
        }
    }

    /**
     * 容器深度诊断（用于运维排查停止/保留容器的退出原因：OOMKilled、ExitCode、重启次数、起止时间等）。
     */
    @SuppressWarnings("unchecked")
    public Map<String, Object> containerDiagnostics(String containerId) {
        Map<String, Object> target = requireManagedContainer(containerId);
        try {
            Map<String, Object> raw = client.inspectContainer(String.valueOf(target.get("id")));
            Map<String, Object> state = raw.get("State") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of();
            Map<String, Object> health = state.get("Health") instanceof Map<?, ?> m
                    ? (Map<String, Object>) m : Map.of();
            Object exitCodeObj = state.getOrDefault("ExitCode", 0);
            int exitCode = exitCodeObj instanceof Number n ? n.intValue() : 0;
            boolean oomKilled = Boolean.TRUE.equals(state.get("OOMKilled"));

            String exitHint;
            if (oomKilled || exitCode == 137) {
                exitHint = "SIGKILL / OOM（可能内存超限被内核强杀）";
            } else if (exitCode == 143) {
                exitHint = "SIGTERM（优雅停机退出）";
            } else if (exitCode == 0) {
                exitHint = "正常退出";
            } else {
                exitHint = "异常退出（ExitCode=" + exitCode + "，建议提取日志排查）";
            }

            Map<String, Object> diag = new LinkedHashMap<>();
            diag.put("id", target.get("id"));
            diag.put("shortId", target.get("shortId"));
            diag.put("name", target.get("name"));
            diag.put("service", target.get("service"));
            diag.put("image", target.get("image"));
            diag.put("state", state.getOrDefault("Status", target.get("state")));
            diag.put("running", Boolean.TRUE.equals(state.get("Running")));
            diag.put("oomKilled", oomKilled);
            diag.put("exitCode", exitCode);
            diag.put("exitHint", exitHint);
            diag.put("error", String.valueOf(state.getOrDefault("Error", "")));
            diag.put("startedAt", String.valueOf(state.getOrDefault("StartedAt", "")));
            diag.put("finishedAt", String.valueOf(state.getOrDefault("FinishedAt", "")));
            diag.put("restartCount", raw.getOrDefault("RestartCount", 0));
            diag.put("healthStatus", String.valueOf(health.getOrDefault("Status", "none")));
            diag.put("networks", target.get("networks"));
            return diag;
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "获取容器诊断信息失败：" + ex.getMessage());
        }
    }

    private void recordFailoverAlertEvent(String serviceCode, List<String> spawned, List<String> retained) {
        if (jdbc == null) {
            return;
        }
        try {
            String dedupKey = "docker-failover:" + serviceCode + ":" + (System.currentTimeMillis() / 60_000L);
            String summary = "服务 [" + serviceCode + "] 容器停止已自动秒级顶替（新副本 " + spawned.size()
                    + "，保留旧容器 " + retained.size() + " 待提取或删除）";
            String detail = "spawned=" + spawned + "; retained=" + retained;
            jdbc.update("""
                    INSERT OR IGNORE INTO sys_alert_event(
                        id, rule_id, service_id, service_code, severity, status, summary, detail,
                        metric_value, dedup_key, started_at, last_seen_at, created_at, updated_at)
                    VALUES (?, 'seed-instance-down', NULL, ?, 'WARNING', 'FIRING', ?, ?, ?, ?,
                            datetime('now'), datetime('now'), datetime('now'), datetime('now'))
                    """, UUID.randomUUID().toString(), serviceCode, summary, detail,
                    (double) spawned.size(), dedupKey);
        } catch (Exception ex) {
            log.debug("写入自动顶替告警事件跳过: {}", ex.getMessage());
        }
    }

    @SuppressWarnings("unchecked")
    private String cloneAndStartFromTemplate(String templateId, String service, String trigger) throws IOException {
        Map<String, Object> inspected = client.inspectContainer(templateId);
        Map<String, Object> config = inspected.get("Config") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();
        Map<String, Object> hostConfig = inspected.get("HostConfig") instanceof Map<?, ?> m
                ? new LinkedHashMap<>((Map<String, Object>) m) : new LinkedHashMap<>();

        // 移除会冲突的 Hostname/MacAddress/固定端口绑定，同时兼容 openEuler Docker 18.09 与 Podman
        config.remove("Hostname");
        config.remove("Domainname");
        config.remove("MacAddress");
        config.remove("OnBuild");
        hostConfig.remove("PortBindings");
        hostConfig.remove("ContainerIDFile");

        Map<String, String> labels = new LinkedHashMap<>();
        if (config.get("Labels") instanceof Map<?, ?> lm) {
            for (Map.Entry<?, ?> e : lm.entrySet()) {
                labels.put(String.valueOf(e.getKey()), String.valueOf(e.getValue()));
            }
        }
        labels.put("com.docker.compose.project", composeProject);
        labels.put("com.docker.compose.service", service);
        labels.put("lqedu.managed", "true");
        labels.put("lqedu.loadbalanced", "true");
        labels.put("lqedu.spawned.by", "console-" + trigger);
        config.put("Labels", labels);

        // 继承模板所属的全部 Docker 网络及服务 DNS 别名（使 edge-lb 与容器间调用秒级发现新副本）
        Map<String, Object> endpointsConfig = new LinkedHashMap<>();
        if (inspected.get("NetworkSettings") instanceof Map<?, ?> ns
                && ns.get("Networks") instanceof Map<?, ?> netMap) {
            for (Object netKey : netMap.keySet()) {
                String netName = String.valueOf(netKey);
                endpointsConfig.put(netName, Map.of("Aliases", List.of(service)));
            }
        }

        Map<String, Object> createSpec = new LinkedHashMap<>(config);
        createSpec.put("HostConfig", hostConfig);
        if (!endpointsConfig.isEmpty()) {
            createSpec.put("NetworkingConfig", Map.of("EndpointsConfig", endpointsConfig));
        }

        String suffix = UUID.randomUUID().toString().replace("-", "").substring(0, 6);
        String newName = composeProject + "-" + service + "-" + trigger + "-" + suffix;
        String newId = client.createContainer(newName, createSpec);
        client.startContainer(newId);
        return newId;
    }

    private void disconnectBusinessNetworks(Map<String, Object> container) {
        String id = String.valueOf(container.get("id"));
        if (container.get("networks") instanceof List<?> nets) {
            for (Object netObj : nets) {
                try {
                    client.disconnectNetwork(String.valueOf(netObj), id);
                } catch (IOException ex) {
                    log.debug("断开容器 {} 网络 {} 跳过: {}", id, netObj, ex.getMessage());
                }
            }
        }
    }

    private String renameAsRetained(Map<String, Object> container, String tag) {
        String currentName = String.valueOf(container.get("name"));
        if (currentName.startsWith("retained-")) {
            return currentName;
        }
        String service = String.valueOf(container.getOrDefault("service", "svc"));
        String shortId = String.valueOf(container.getOrDefault("shortId", "old"));
        String newName = "retained-" + service + "-" + tag + "-" + (System.currentTimeMillis() / 1000) + "-" + shortId;
        try {
            client.renameContainer(String.valueOf(container.get("id")), newName);
            return newName;
        } catch (IOException ex) {
            log.debug("保留容器重命名跳过: {}", ex.getMessage());
            return currentName;
        }
    }

    private List<Map<String, Object>> findManagedServiceContainers(String serviceCode) throws IOException {
        List<Map<String, Object>> matches = new ArrayList<>();
        for (Map<String, Object> raw : client.listContainers()) {
            if (isManagedContainer(raw)) {
                Map<String, Object> norm = normalizeContainer(raw);
                if (serviceCode.equalsIgnoreCase(String.valueOf(norm.get("service")))) {
                    matches.add(norm);
                }
            }
        }
        return matches;
    }

    private Map<String, Object> requireManagedContainer(String idOrName) {
        if (!client.isEnabled()) {
            throw new ApiException(HttpStatus.SERVICE_UNAVAILABLE, "基座 Docker 编排控制未启用。");
        }
        if (idOrName == null || idOrName.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "容器 ID 不能为空。");
        }
        String needle = idOrName.trim();
        try {
            for (Map<String, Object> raw : client.listContainers()) {
                String fullId = String.valueOf(raw.getOrDefault("Id", ""));
                String name = extractName(raw);
                boolean matched = fullId.equals(needle) || fullId.startsWith(needle) || name.equals(needle);
                if (matched) {
                    if (!isManagedContainer(raw)) {
                        throw new ApiException(HttpStatus.FORBIDDEN,
                                "安全拦截：容器「" + name + "」不属于本平台受管集群（" + composeProject + "），禁止越权操控。");
                    }
                    return normalizeContainer(raw);
                }
            }
            throw new ApiException(HttpStatus.NOT_FOUND, "未找到目标容器：" + needle);
        } catch (ApiException ex) {
            throw ex;
        } catch (IOException ex) {
            throw new ApiException(HttpStatus.BAD_GATEWAY, "连接宿主机 Docker 失败：" + ex.getMessage());
        }
    }

    private boolean isManagedContainer(Map<String, Object> raw) {
        Object labelsObj = raw.get("Labels");
        if (!(labelsObj instanceof Map<?, ?> labels)) {
            return false;
        }
        Object proj = labels.get("com.docker.compose.project");
        if (proj != null && composeProject.equalsIgnoreCase(String.valueOf(proj).trim())) {
            return true;
        }
        return "true".equalsIgnoreCase(String.valueOf(labels.get("lqedu.managed")));
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> normalizeContainer(Map<String, Object> raw) {
        String fullId = String.valueOf(raw.getOrDefault("Id", ""));
        String shortId = fullId.length() > 12 ? fullId.substring(0, 12) : fullId;
        String name = extractName(raw);
        Map<String, Object> labels = raw.get("Labels") instanceof Map<?, ?> m
                ? (Map<String, Object>) m : Map.of();
        String service = String.valueOf(labels.getOrDefault("com.docker.compose.service", name));
        String tier = String.valueOf(labels.getOrDefault("lqedu.tier", "service"));
        boolean lbLabel = "true".equalsIgnoreCase(String.valueOf(labels.get("lqedu.loadbalanced")));
        String state = String.valueOf(raw.getOrDefault("State", "unknown"));
        boolean retained = !"running".equals(state) || name.startsWith("retained-");

        List<String> networks = new ArrayList<>();
        if (raw.get("NetworkSettings") instanceof Map<?, ?> ns
                && ns.get("Networks") instanceof Map<?, ?> netMap) {
            for (Object key : netMap.keySet()) {
                networks.add(String.valueOf(key));
            }
        }

        List<String> publishedPorts = new ArrayList<>();
        if (raw.get("Ports") instanceof List<?> ports) {
            for (Object pObj : ports) {
                if (pObj instanceof Map<?, ?> pm && pm.get("PublicPort") != null) {
                    publishedPorts.add(pm.get("PublicPort") + "->" + pm.get("PrivatePort"));
                }
            }
        }

        Map<String, Object> item = new LinkedHashMap<>();
        item.put("id", fullId);
        item.put("shortId", shortId);
        item.put("name", name);
        item.put("service", service);
        item.put("tier", tier);
        item.put("loadBalanced", lbLabel);
        item.put("retained", retained);
        item.put("image", String.valueOf(raw.getOrDefault("Image", "")));
        item.put("state", state);
        item.put("status", String.valueOf(raw.getOrDefault("Status", "")));
        item.put("networks", networks);
        item.put("publishedPorts", publishedPorts);
        return item;
    }

    private List<Map<String, Object>> aggregateServices(
            List<Map<String, Object>> containers,
            Map<String, DockerServicePolicy> policies
    ) {
        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> c : containers) {
            String svc = String.valueOf(c.get("service"));
            grouped.computeIfAbsent(svc, k -> new ArrayList<>()).add(c);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : grouped.entrySet()) {
            String svc = entry.getKey();
            List<Map<String, Object>> list = entry.getValue();
            long running = list.stream().filter(c -> "running".equals(c.get("state"))).count();
            long stopped = list.size() - running;
            DockerServicePolicy policy = policies.get(svc);
            int desired = policy != null ? policy.desiredReplicas() : Math.max(1, (int) running);
            boolean autoFailover = policy == null || policy.autoFailover();
            String lbStrategy = policy != null ? policy.lbStrategy() : "ROUND_ROBIN";
            boolean lb = desired > 1 || running > 1 || list.stream().anyMatch(c -> Boolean.TRUE.equals(c.get("loadBalanced")));
            Set<String> nets = new LinkedHashSet<>();
            for (Map<String, Object> c : list) {
                if (c.get("networks") instanceof List<?> nList) {
                    for (Object n : nList) nets.add(String.valueOf(n));
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("service", svc);
            row.put("tier", list.get(0).get("tier"));
            row.put("desiredReplicas", desired);
            row.put("totalReplicas", list.size());
            row.put("runningReplicas", running);
            row.put("retainedStoppedReplicas", stopped);
            row.put("autoFailover", autoFailover);
            row.put("lbStrategy", lbStrategy);
            row.put("loadBalanced", lb);
            row.put("networks", new ArrayList<>(nets));
            result.add(row);
        }
        return result;
    }

    private List<Map<String, Object>> filterNetworks(List<Map<String, Object>> allNetworks) {
        List<Map<String, Object>> out = new ArrayList<>();
        for (Map<String, Object> n : allNetworks) {
            String name = String.valueOf(n.getOrDefault("Name", ""));
            if (name.contains("lqedu") || name.contains(composeProject)) {
                Map<String, Object> item = new LinkedHashMap<>();
                item.put("name", name);
                item.put("driver", String.valueOf(n.getOrDefault("Driver", "bridge")));
                item.put("internal", Boolean.TRUE.equals(n.get("Internal")));
                int attached = n.get("Containers") instanceof Map<?, ?> cm ? cm.size() : 0;
                item.put("containerCount", attached);
                out.add(item);
            }
        }
        return out;
    }

    private String extractName(Map<String, Object> raw) {
        if (raw.get("Names") instanceof List<?> names && !names.isEmpty()) {
            String n = String.valueOf(names.get(0));
            return n.startsWith("/") ? n.substring(1) : n;
        }
        return String.valueOf(raw.getOrDefault("Id", "unknown"));
    }
}
