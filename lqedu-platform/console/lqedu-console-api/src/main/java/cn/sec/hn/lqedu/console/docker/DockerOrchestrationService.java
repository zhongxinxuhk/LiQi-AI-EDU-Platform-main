package cn.sec.hn.lqedu.console.docker;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;

import java.io.IOException;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;

/**
 * 基座控制面 Docker 集群编排治理服务：
 * - 唯一持有宿主机 Docker 管控权限，负责观测与操控本平台 Compose 服务簇；
 * - 强白名单隔离：仅允许操作属于本平台 Compose 项目（默认 forge-ai-lab）或带 lqedu.managed=true 标签的容器；
 * - 保护基座自身（console-api）禁止通过 API 直接停止，防止误操作导致控制台失联。
 */
@Service
public class DockerOrchestrationService {

    private final DockerEngineClient client;
    private final AuditService audit;
    private final String composeProject;

    @Autowired
    public DockerOrchestrationService(
            DockerEngineClient client,
            AuditService audit,
            @Value("${lqedu.docker.compose-project:${LQEDU_DOCKER_COMPOSE_PROJECT:forge-ai-lab}}") String composeProject
    ) {
        this.client = client;
        this.audit = audit;
        this.composeProject = (composeProject == null || composeProject.isBlank()) ? "forge-ai-lab" : composeProject.trim();
    }

    public Map<String, Object> overview() {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("enabled", client.isEnabled());
        out.put("endpoint", client.endpointDescriptor());
        out.put("composeProject", composeProject);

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

            List<Map<String, Object>> serviceGroups = aggregateServices(managedContainers);
            List<Map<String, Object>> managedNetworks = filterNetworks(allNetworks);

            long running = managedContainers.stream().filter(c -> "running".equals(c.get("state"))).count();
            long lbServices = serviceGroups.stream().filter(s -> Boolean.TRUE.equals(s.get("loadBalanced"))).count();

            out.put("connected", true);
            out.put("engineVersion", info.getOrDefault("ServerVersion", "unknown"));
            out.put("hostCpus", info.getOrDefault("NCPU", 0));
            out.put("hostMemoryBytes", info.getOrDefault("MemTotal", 0L));
            out.put("managedContainerCount", managedContainers.size());
            out.put("runningContainerCount", running);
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
            throw new ApiException(HttpStatus.CONFLICT, "禁止通过基座接口直接停止基座自身（console-api），以免控制面失联。");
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

    @SuppressWarnings("unchecked")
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
        item.put("image", String.valueOf(raw.getOrDefault("Image", "")));
        item.put("state", String.valueOf(raw.getOrDefault("State", "unknown")));
        item.put("status", String.valueOf(raw.getOrDefault("Status", "")));
        item.put("networks", networks);
        item.put("publishedPorts", publishedPorts);
        return item;
    }

    private List<Map<String, Object>> aggregateServices(List<Map<String, Object>> containers) {
        Map<String, List<Map<String, Object>>> grouped = new LinkedHashMap<>();
        for (Map<String, Object> c : containers) {
            String svc = String.valueOf(c.get("service"));
            grouped.computeIfAbsent(svc, k -> new ArrayList<>()).add(c);
        }
        List<Map<String, Object>> result = new ArrayList<>();
        for (Map.Entry<String, List<Map<String, Object>>> entry : grouped.entrySet()) {
            List<Map<String, Object>> list = entry.getValue();
            long running = list.stream().filter(c -> "running".equals(c.get("state"))).count();
            boolean lb = list.size() > 1 || list.stream().anyMatch(c -> Boolean.TRUE.equals(c.get("loadBalanced")));
            Set<String> nets = new LinkedHashSet<>();
            for (Map<String, Object> c : list) {
                if (c.get("networks") instanceof List<?> nList) {
                    for (Object n : nList) nets.add(String.valueOf(n));
                }
            }
            Map<String, Object> row = new LinkedHashMap<>();
            row.put("service", entry.getKey());
            row.put("tier", list.get(0).get("tier"));
            row.put("totalReplicas", list.size());
            row.put("runningReplicas", running);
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
