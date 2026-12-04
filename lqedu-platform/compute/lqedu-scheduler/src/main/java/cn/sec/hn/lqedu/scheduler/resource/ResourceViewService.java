package cn.sec.hn.lqedu.scheduler.resource;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;

/**
 * 节点心跳受理与算力当量视图 [TD-6.1 / TD-6.3 / TD-6.6]。
 */
@Service
public class ResourceViewService {

    private static final Set<String> PROVIDERS = Set.of("DOCKER", "OPENSTACK", "PVE", "SLURM");
    private static final Set<String> STATUSES = Set.of("READY", "DRAINING", "OFFLINE");

    private final ResourceViewRepository views;
    private final int staleSeconds;

    public ResourceViewService(ResourceViewRepository views,
                               @Value("${lqedu.scheduler.node-stale-seconds:30}") int staleSeconds) {
        this.views = views;
        this.staleSeconds = staleSeconds;
    }

    @Transactional
    public NodeResourceView heartbeat(NodeHeartbeatRequest request) {
        if (request == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "心跳请求不能为空。");
        }
        String nodeId = requireText(request.nodeId(), "节点编号不能为空。", 160);
        String poolId = defaultText(request.poolId(), "default", 160);
        String hostname = defaultText(request.hostname(), nodeId, 255);
        String provider = enumText(request.provider(), "DOCKER", PROVIDERS, "Provider");
        String status = enumText(request.status(), "READY", STATUSES, "节点状态");
        int totalCpu = positive(request.totalCpuCores(), "CPU 核数", 1, 1024);
        int usedCpu = nonNegative(request.usedCpuCores(), 0, "已用 CPU", 1024);
        int totalMemory = positive(request.totalMemoryMb(), "内存", 1, 4_194_304);
        int usedMemory = nonNegative(request.usedMemoryMb(), 0, "已用内存", 4_194_304);
        int totalGpu = nonNegative(request.totalGpuCount(), 0, "GPU 数量", 64);
        int usedGpu = nonNegative(request.usedGpuCount(), 0, "已用 GPU", 64);
        if (usedCpu > totalCpu) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "已用 CPU 不能超过总 CPU。");
        }
        if (usedMemory > totalMemory) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "已用内存不能超过总内存。");
        }
        if (usedGpu > totalGpu) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "已用 GPU 不能超过总 GPU。");
        }

        Instant now = Instant.now();
        NodeHeartbeatRequest normalized = new NodeHeartbeatRequest(
                nodeId, poolId, hostname, provider, status, totalCpu, usedCpu,
                totalMemory, usedMemory, totalGpu, usedGpu,
                optionalText(request.gpuModel(), "GPU 型号", 160),
                normalizeImages(request.imageIds()));
        views.upsert(normalized, now);
        return require(nodeId);
    }

    public List<NodeResourceView> list(boolean includeStale) {
        Instant now = Instant.now();
        List<NodeResourceView> result = new ArrayList<>();
        for (NodeResourceView view : views.findAll()) {
            boolean fresh = isFresh(view, now);
            if (includeStale || fresh) {
                result.add(view.withFresh(fresh));
            }
        }
        return result;
    }

    public NodeResourceView get(String nodeId) {
        return get(nodeId, true);
    }

    public List<NodeResourceView> freshReady() {
        Instant now = Instant.now();
        List<NodeResourceView> result = new ArrayList<>();
        for (NodeResourceView view : views.findAll()) {
            if (isFresh(view, now) && "READY".equals(view.status())) {
                result.add(view.withFresh(true));
            }
        }
        return result;
    }

    private NodeResourceView require(String nodeId) {
        return get(nodeId, true);
    }

    private NodeResourceView get(String nodeId, boolean markFresh) {
        NodeResourceView view = views.findById(requireText(nodeId, "节点编号不能为空。", 160))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "节点资源视图不存在。"));
        return markFresh ? view.withFresh(isFresh(view, Instant.now())) : view;
    }

    private boolean isFresh(NodeResourceView view, Instant now) {
        return !view.lastHeartbeatAt().isBefore(now.minusSeconds(staleSeconds));
    }

    private static List<String> normalizeImages(List<String> images) {
        if (images == null || images.isEmpty()) {
            return List.of();
        }
        LinkedHashSet<String> unique = new LinkedHashSet<>();
        for (String image : images) {
            if (image == null || image.isBlank()) {
                continue;
            }
            String trimmed = image.trim();
            if (trimmed.length() > 200) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "镜像编号不能超过 200 字符。");
            }
            unique.add(trimmed);
        }
        if (unique.size() > 100) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "镜像编号不能超过 100 个。");
        }
        return List.copyOf(unique);
    }

    private static int positive(Integer value, String name, int min, int max) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, name + "不能为空。");
        }
        if (value < min || value > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    name + "必须在 " + min + " 到 " + max + " 之间。");
        }
        return value;
    }

    private static int nonNegative(Integer value, int defaultValue, String name, int max) {
        int actual = value == null ? defaultValue : value;
        if (actual < 0 || actual > max) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    name + "必须在 0 到 " + max + " 之间。");
        }
        return actual;
    }

    private static String requireText(String value, String message, int maxLength) {
        if (value == null || value.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "字段长度不能超过 " + maxLength + " 字符。");
        }
        return trimmed;
    }

    private static String defaultText(String value, String defaultValue, int maxLength) {
        if (value == null || value.isBlank()) {
            return defaultValue;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "字段长度不能超过 " + maxLength + " 字符。");
        }
        return trimmed;
    }

    private static String enumText(String value, String defaultValue, Set<String> allowed,
                                   String name) {
        String actual = value == null || value.isBlank()
                ? defaultValue : value.trim().toUpperCase(Locale.ROOT);
        if (!allowed.contains(actual)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, name + "不合法：" + actual);
        }
        return actual;
    }

    private static String optionalText(String value, String name, int maxLength) {
        if (value == null || value.isBlank()) {
            return null;
        }
        String trimmed = value.trim();
        if (trimmed.length() > maxLength) {
            throw new ApiException(HttpStatus.BAD_REQUEST, name + "不能超过 " + maxLength + " 字符。");
        }
        return trimmed;
    }
}
