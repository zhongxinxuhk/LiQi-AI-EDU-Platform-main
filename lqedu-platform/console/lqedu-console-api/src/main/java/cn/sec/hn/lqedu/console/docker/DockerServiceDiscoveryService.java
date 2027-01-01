package cn.sec.hn.lqedu.console.docker;

import cn.sec.hn.lqedu.console.registry.RegistryService;
import cn.sec.hn.lqedu.console.service.ServiceCatalog;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * 宿主机基座 · Docker 容器自动发现与服务项地址同步引擎（Pull 通道）：
 * 1) 当用户执行 docker compose up -d 后，自动扫描本平台受管容器的桥接 IP（优先 lqedu-host-link 网段）
 *    与容器内网 DNS 服务名，免手工填表即可完成全部服务项与多副本实例注册；
 * 2) 严格遵循 AUTO / MANUAL 防覆盖策略：运维手工锁定地址的服务不覆盖主地址，仅同步实例与内网 DNS 提示；
 * 3) 同时自动发现 redis / rabbitmq 容器内网桥接地址，供基座性能监控零宿主机端口暴露直采指标。
 */
@Service
public class DockerServiceDiscoveryService {

    private static final Logger log = LoggerFactory.getLogger(DockerServiceDiscoveryService.class);

    public record DiscoveredMiddleware(String kind, String name, String host, int port, String network) {}

    private record ContainerEndpoint(
            String shortId,
            String containerName,
            String composeService,
            String ip,
            String network,
            String image
    ) {}

    private static final Map<String, String> COMPOSE_TO_CATALOG_CODE = Map.ofEntries(
            Map.entry("gateway", "gateway"),
            Map.entry("iam", "iam"),
            Map.entry("academic", "academic"),
            Map.entry("lab", "lab"),
            Map.entry("audit", "audit"),
            Map.entry("ops", "ops"),
            Map.entry("scheduler", "scheduler"),
            Map.entry("provisioner", "provisioner"),
            Map.entry("node-agent", "node-agent"),
            Map.entry("student-web", "student-web"),
            Map.entry("ops-web", "ops-web"),
            Map.entry("teacher-web", "teacher-web"),
            Map.entry("frontend", "student-web")
    );

    private final DockerEngineClient client;
    private final JdbcTemplate jdbc;
    private final RegistryService registryService;
    private final String composeProject;
    private final Map<String, DiscoveredMiddleware> middlewareCache = new ConcurrentHashMap<>();

    @Autowired
    public DockerServiceDiscoveryService(
            DockerEngineClient client,
            JdbcTemplate jdbc,
            RegistryService registryService,
            @Value("${lqedu.docker.compose-project:${LQEDU_DOCKER_COMPOSE_PROJECT:forge-ai-lab}}") String composeProject
    ) {
        this.client = client;
        this.jdbc = jdbc;
        this.registryService = registryService;
        this.composeProject = (composeProject == null || composeProject.isBlank())
                ? "forge-ai-lab" : composeProject.trim();
    }

    @Scheduled(fixedDelayString = "${lqedu.docker.discovery-sync-ms:10000}",
            initialDelayString = "${lqedu.docker.discovery-initial-delay-ms:6000}")
    public void scheduledSync() {
        syncFromContainersQuietly();
    }

    public void syncFromContainersQuietly() {
        try {
            syncFromContainers();
        } catch (Exception ex) {
            log.debug("Docker 容器地址自动发现跳过: {}", ex.getMessage());
        }
    }

    public Optional<DiscoveredMiddleware> discoverMiddleware(String kind) {
        if (kind == null || kind.isBlank()) {
            return Optional.empty();
        }
        String key = kind.trim().toUpperCase(Locale.ROOT);
        DiscoveredMiddleware cached = middlewareCache.get(key);
        if (cached != null) {
            return Optional.of(cached);
        }
        syncFromContainersQuietly();
        return Optional.ofNullable(middlewareCache.get(key));
    }

    public synchronized Map<String, Object> syncFromContainers() {
        Map<String, Object> summary = new LinkedHashMap<>();
        summary.put("connected", false);
        summary.put("syncedServices", 0);
        summary.put("syncedInstances", 0);
        summary.put("discoveredMiddleware", List.of());

        if (!client.isEnabled() || !client.isSocketAvailable()) {
            summary.put("message", "宿主机容器引擎未连接，跳过自动发现");
            return summary;
        }

        List<Map<String, Object>> containers;
        try {
            containers = client.listContainers();
        } catch (Exception ex) {
            summary.put("message", "查询容器列表失败：" + ex.getMessage());
            return summary;
        }

        Map<String, List<ContainerEndpoint>> runningByCatalogCode = new LinkedHashMap<>();
        Map<String, DiscoveredMiddleware> freshMiddleware = new LinkedHashMap<>();

        for (Map<String, Object> raw : containers) {
            if (!isManagedContainer(raw)) {
                continue;
            }
            String state = String.valueOf(raw.getOrDefault("State", "")).toLowerCase(Locale.ROOT);
            if (!"running".equals(state)) {
                continue;
            }
            String composeService = extractComposeService(raw);
            if (composeService.isBlank()) {
                continue;
            }
            String[] netIp = extractBestNetworkAndIp(raw);
            if (netIp == null || netIp[1].isBlank()) {
                continue;
            }
            String fullId = String.valueOf(raw.getOrDefault("Id", ""));
            String shortId = fullId.length() > 12 ? fullId.substring(0, 12) : fullId;
            String name = extractName(raw);
            String image = String.valueOf(raw.getOrDefault("Image", ""));

            // 1. 识别 Redis / RabbitMQ 中间件容器（供基座零端口暴露监控）
            String lowerSvc = composeService.toLowerCase(Locale.ROOT);
            if ("redis".equals(lowerSvc)) {
                freshMiddleware.put("REDIS", new DiscoveredMiddleware(
                        "REDIS", "Docker 内网 Redis (自动发现)", netIp[1], 6379, netIp[0]));
                continue;
            }
            if ("rabbitmq".equals(lowerSvc)) {
                freshMiddleware.put("RABBITMQ", new DiscoveredMiddleware(
                        "RABBITMQ", "Docker 内网 RabbitMQ (自动发现)", netIp[1], 15672, netIp[0]));
                continue;
            }

            // 2. 映射到固定服务目录编码
            String catalogCode = COMPOSE_TO_CATALOG_CODE.get(lowerSvc);
            if (catalogCode == null || "console-api".equals(catalogCode)) {
                continue;
            }
            runningByCatalogCode
                    .computeIfAbsent(catalogCode, k -> new ArrayList<>())
                    .add(new ContainerEndpoint(shortId, name, composeService, netIp[1], netIp[0], image));
        }

        middlewareCache.clear();
        middlewareCache.putAll(freshMiddleware);

        int syncedServices = 0;
        int syncedInstances = 0;
        if (jdbc != null) {
            for (Map.Entry<String, List<ContainerEndpoint>> entry : runningByCatalogCode.entrySet()) {
                String code = entry.getKey();
                List<ContainerEndpoint> endpoints = entry.getValue();
                Optional<ServiceCatalog.Entry> catalogOpt = ServiceCatalog.find(code);
                if (catalogOpt.isEmpty() || endpoints.isEmpty()) {
                    continue;
                }
                ServiceCatalog.Entry catalog = catalogOpt.get();
                List<Map<String, Object>> svcRows = jdbc.queryForList(
                        "SELECT id, endpoint, address_source FROM sys_service WHERE code = ?", code);
                if (svcRows.isEmpty()) {
                    continue;
                }
                Map<String, Object> svcRow = svcRows.get(0);
                String serviceId = String.valueOf(svcRow.get("id"));
                String addressSource = String.valueOf(svcRow.getOrDefault("address_source", "AUTO"));
                String currentEndpoint = svcRow.get("endpoint") == null ? "" : String.valueOf(svcRow.get("endpoint"));

                ContainerEndpoint primary = endpoints.get(0);
                String scheme = catalog.protocol().toLowerCase(Locale.ROOT);
                int port = catalog.port();
                String hostEndpoint = scheme + "://" + primary.ip() + ":" + port;
                String healthPath = catalog.healthPath().startsWith("/")
                        ? catalog.healthPath() : "/" + catalog.healthPath();
                String hostHealthUrl = hostEndpoint + healthPath;
                String internalEndpoint = scheme + "://" + primary.composeService() + ":" + port;

                boolean allowAutoUpdate = !"MANUAL".equalsIgnoreCase(addressSource) || currentEndpoint.isBlank();
                if (allowAutoUpdate) {
                    jdbc.update("""
                            UPDATE sys_service
                               SET endpoint = ?,
                                   health_url = ?,
                                   internal_endpoint = ?,
                                   address_source = 'AUTO',
                                   enabled = 1,
                                   drift_state = 'IN_SYNC',
                                   registered_at = COALESCE(registered_at, datetime('now')),
                                   updated_at = datetime('now')
                             WHERE id = ?
                            """, hostEndpoint, hostHealthUrl, internalEndpoint, serviceId);
                } else {
                    jdbc.update("""
                            UPDATE sys_service
                               SET internal_endpoint = ?,
                                   updated_at = datetime('now')
                             WHERE id = ?
                            """, internalEndpoint, serviceId);
                }

                // 清理旧的 manual 占位实例，并登记全部活跃容器副本
                jdbc.update("DELETE FROM sys_service_instance WHERE service_id = ? AND instance_key LIKE 'manual:%'",
                        serviceId);

                Set<String> activeKeys = new LinkedHashSet<>();
                for (ContainerEndpoint ep : endpoints) {
                    // 与 RegistryManifestReporter.buildInstanceKey(code, hostname, port) 严格对齐，避免 Push/Pull 重复计数
                    String instanceKey = code + ":" + ep.shortId() + ":" + port;
                    activeKeys.add(instanceKey);
                    String instHealthUrl = scheme + "://" + ep.ip() + ":" + port + healthPath;
                    jdbc.update("""
                            INSERT INTO sys_service_instance(id, service_id, instance_key, host, port, zone,
                                version, health_url, started_at, last_seen_at, state, last_note,
                                last_seen_source, created_at, updated_at)
                            VALUES (?, ?, ?, ?, ?, ?, ?, ?, datetime('now'), datetime('now'), 'UP', ?,
                                    'ACTIVE', datetime('now'), datetime('now'))
                            ON CONFLICT(service_id, instance_key) DO UPDATE SET
                                host = excluded.host,
                                port = excluded.port,
                                zone = excluded.zone,
                                health_url = excluded.health_url,
                                state = 'UP',
                                last_seen_at = datetime('now'),
                                last_note = excluded.last_note,
                                last_seen_source = 'ACTIVE',
                                updated_at = datetime('now')
                            """,
                            UUID.randomUUID().toString(), serviceId, instanceKey, ep.ip(), port,
                            "docker:" + ep.network(), "0.1.0", instHealthUrl,
                            "Docker 自动发现 (" + ep.containerName() + ")");
                    syncedInstances++;
                }

                // 将不再运行的旧容器实例标为 DOWN
                List<String> existingKeys = jdbc.queryForList("""
                        SELECT instance_key FROM sys_service_instance
                         WHERE service_id = ? AND instance_key LIKE ? AND state <> 'DOWN'
                        """, String.class, serviceId, code + ":%:" + port);
                for (String oldKey : existingKeys) {
                    if (!activeKeys.contains(oldKey)) {
                        jdbc.update("""
                                UPDATE sys_service_instance
                                   SET state = 'DOWN', last_note = '容器已停止或被替换', updated_at = datetime('now')
                                 WHERE service_id = ? AND instance_key = ?
                                """, serviceId, oldKey);
                    }
                }

                if (registryService != null) {
                    registryService.refreshServiceState(serviceId);
                }
                syncedServices++;
            }
        }

        List<Map<String, Object>> mwList = new ArrayList<>();
        for (DiscoveredMiddleware mw : freshMiddleware.values()) {
            mwList.add(Map.of(
                    "kind", mw.kind(),
                    "name", mw.name(),
                    "endpoint", mw.host() + ":" + mw.port(),
                    "network", mw.network()
            ));
        }

        summary.put("connected", true);
        summary.put("syncedServices", syncedServices);
        summary.put("syncedInstances", syncedInstances);
        summary.put("discoveredMiddleware", mwList);
        return summary;
    }

    private boolean isManagedContainer(Map<String, Object> raw) {
        if (!(raw.get("Labels") instanceof Map<?, ?> labels)) {
            return false;
        }
        Object proj = labels.get("com.docker.compose.project");
        if (proj != null && composeProject.equalsIgnoreCase(String.valueOf(proj).trim())) {
            return true;
        }
        return "true".equalsIgnoreCase(String.valueOf(labels.get("lqedu.managed")));
    }

    private String extractComposeService(Map<String, Object> raw) {
        if (raw.get("Labels") instanceof Map<?, ?> labels) {
            Object svc = labels.get("com.docker.compose.service");
            if (svc != null && !String.valueOf(svc).isBlank()) {
                return String.valueOf(svc).trim();
            }
        }
        return "";
    }

    /**
     * 按宿主机可达性优先级选取容器桥接 IP：
     * 1) lqedu-host-link（专为宿主机基座直连建立的桥接网段，100% 路由可达）
     * 2) lqedu-internal（同机内网隔离桥）
     * 3) 其他任意带有效 IPv4 的容器网络
     */
    static String[] extractBestNetworkAndIp(Map<String, Object> raw) {
        if (!(raw.get("NetworkSettings") instanceof Map<?, ?> ns)
                || !(ns.get("Networks") instanceof Map<?, ?> nets)) {
            return null;
        }
        String[] internalCandidate = null;
        String[] fallbackCandidate = null;

        for (Map.Entry<?, ?> e : nets.entrySet()) {
            String netName = String.valueOf(e.getKey());
            if (!(e.getValue() instanceof Map<?, ?> netInfo)) {
                continue;
            }
            Object ipObj = netInfo.get("IPAddress");
            String ip = ipObj == null ? "" : String.valueOf(ipObj).trim();
            if (ip.isEmpty()) {
                continue;
            }
            String lower = netName.toLowerCase(Locale.ROOT);
            if (lower.endsWith("lqedu-host-link") || lower.contains("host-link")) {
                return new String[]{netName, ip};
            }
            if (lower.endsWith("lqedu-internal") || lower.contains("internal")) {
                internalCandidate = new String[]{netName, ip};
            } else if (fallbackCandidate == null) {
                fallbackCandidate = new String[]{netName, ip};
            }
        }
        return internalCandidate != null ? internalCandidate : fallbackCandidate;
    }

    private String extractName(Map<String, Object> raw) {
        if (raw.get("Names") instanceof List<?> names && !names.isEmpty()) {
            String n = String.valueOf(names.get(0));
            return n.startsWith("/") ? n.substring(1) : n;
        }
        return String.valueOf(raw.getOrDefault("Id", ""));
    }
}
