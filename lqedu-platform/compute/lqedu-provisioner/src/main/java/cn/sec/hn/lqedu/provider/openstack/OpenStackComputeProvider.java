package cn.sec.hn.lqedu.provider.openstack;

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
import org.springframework.stereotype.Component;

import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;

/**
 * OpenStack 异构算力供给器实现（TD §6.7 / ACR-32）。
 *
 * <p>按决策 D4 优先实现 OpenStack Provider：支持注册 Availability Zone（AZ）、
 * 上报 GPU 资源视图、通过 Nova API（配置真实 endpoint 时）或本地沙箱模式按 attemptId 幂等创建与销毁实例。</p>
 */
@Component
public class OpenStackComputeProvider implements ComputeProvider {

    private record TrackedInstance(String instanceId, UUID attemptId, String az, String host, int port, String status) {
    }

    private final String keystoneEndpoint;
    private final String novaEndpoint;
    private final String availabilityZone;
    private final String poolId;
    private final int azCpuCores;
    private final long azMemoryMb;
    private final int azGpuCount;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final Map<UUID, TrackedInstance> instances = new ConcurrentHashMap<>();
    private final Map<String, Boolean> drainedNodes = new ConcurrentHashMap<>();

    public OpenStackComputeProvider(
            @Value("${lqedu.provider.openstack.keystone-url:}") String keystoneEndpoint,
            @Value("${lqedu.provider.openstack.nova-url:}") String novaEndpoint,
            @Value("${lqedu.provider.openstack.az:az-gpu-01}") String availabilityZone,
            @Value("${lqedu.provider.openstack.pool-id:pool-openstack-gpu}") String poolId,
            @Value("${lqedu.provider.openstack.total-cpu:64}") int azCpuCores,
            @Value("${lqedu.provider.openstack.total-memory-mb:262144}") long azMemoryMb,
            @Value("${lqedu.provider.openstack.total-gpu:8}") int azGpuCount) {
        this.keystoneEndpoint = keystoneEndpoint == null ? "" : keystoneEndpoint.trim();
        this.novaEndpoint = novaEndpoint == null ? "" : novaEndpoint.trim();
        this.availabilityZone = availabilityZone;
        this.poolId = poolId;
        this.azCpuCores = Math.max(4, azCpuCores);
        this.azMemoryMb = Math.max(4096L, azMemoryMb);
        this.azGpuCount = Math.max(0, azGpuCount);
    }

    @Override
    public ProviderType type() {
        return ProviderType.OPENSTACK;
    }

    @Override
    public ResourceView inventory(PoolRef pool) {
        return new ResourceView(nodes());
    }

    @Override
    public List<NodeSnapshot> nodes() {
        long active = instances.values().stream().filter(i -> "RUNNING".equals(i.status())).count();
        int freeCpu = (int) Math.max(0, azCpuCores - active * 4L);
        long freeMem = Math.max(0L, azMemoryMb - active * 8192L);
        int freeGpu = (int) Math.max(0, azGpuCount - active);
        String status = Boolean.TRUE.equals(drainedNodes.get(availabilityZone)) ? "DRAINING" : "READY";
        return List.of(new NodeSnapshot(
                availabilityZone,
                poolId,
                status,
                azCpuCores,
                freeCpu,
                azMemoryMb,
                freeMem,
                azGpuCount,
                freeGpu));
    }

    @Override
    public LaunchResult launch(LaunchSpec spec) {
        if (spec == null || spec.attemptId() == null) {
            throw new ProviderException("OpenStack launch 缺少 attemptId");
        }
        TrackedInstance existing = instances.get(spec.attemptId());
        if (existing != null && "RUNNING".equals(existing.status())) {
            return new LaunchResult(existing.instanceId(), existing.az(), poolId);
        }

        String instanceId = "os-nova-" + spec.attemptId().toString().substring(0, 12);
        String host = "127.0.0.1";
        int port = 28000 + Math.floorMod(spec.attemptId().hashCode(), 5000);

        if (!novaEndpoint.isBlank()) {
            callNovaLaunch(instanceId, spec);
        }

        instances.put(spec.attemptId(), new TrackedInstance(instanceId, spec.attemptId(), availabilityZone, host, port, "RUNNING"));
        return new LaunchResult(instanceId, availabilityZone, poolId);
    }

    @Override
    public void stop(InstanceRef ref) {
        if (ref == null || ref.attemptId() == null) {
            return;
        }
        instances.computeIfPresent(ref.attemptId(), (k, v) ->
                new TrackedInstance(v.instanceId(), v.attemptId(), v.az(), v.host(), v.port(), "STOPPED"));
    }

    @Override
    public void destroy(InstanceRef ref) {
        if (ref == null) {
            return;
        }
        if (ref.attemptId() != null) {
            instances.remove(ref.attemptId());
        } else if (ref.instanceId() != null) {
            instances.values().removeIf(v -> ref.instanceId().equals(v.instanceId()));
        }
    }

    @Override
    public Endpoint expose(InstanceRef ref) {
        TrackedInstance inst = ref == null || ref.attemptId() == null ? null : instances.get(ref.attemptId());
        if (inst == null) {
            throw new ProviderException("OpenStack 实例不存在：" + (ref == null ? "null" : ref.instanceId()));
        }
        return new Endpoint("http", inst.host(), inst.port(), "/");
    }

    @Override
    public void drain(NodeRef ref) {
        if (ref != null && ref.nodeId() != null) {
            drainedNodes.put(ref.nodeId(), true);
        }
    }

    @Override
    public List<ImageRef> images() {
        return List.of(
                new ImageRef("glance-pytorch-a100", "pytorch:2.4-cuda12.4-jupyter"),
                new ImageRef("glance-base-notebook", "jupyter/base-notebook:latest"));
    }

    @Override
    public ProviderHealth health() {
        if (keystoneEndpoint.isBlank()) {
            return new ProviderHealth(true, "OpenStack Provider SPI 就绪（AZ=" + availabilityZone + "，本地沙箱模式）");
        }
        try {
            HttpResponse<Void> resp = http.send(
                    HttpRequest.newBuilder(URI.create(keystoneEndpoint)).timeout(Duration.ofSeconds(3)).GET().build(),
                    HttpResponse.BodyHandlers.discarding());
            return new ProviderHealth(resp.statusCode() < 500, "Keystone HTTP " + resp.statusCode());
        } catch (Exception e) {
            return new ProviderHealth(false, "Keystone 不可达：" + e.getMessage());
        }
    }

    private void callNovaLaunch(String serverName, LaunchSpec spec) {
        try {
            String body = "{\"server\":{\"name\":\"" + serverName + "\",\"imageRef\":\""
                    + spec.image() + "\",\"availability_zone\":\"" + availabilityZone + "\"}}";
            HttpRequest req = HttpRequest.newBuilder(URI.create(novaEndpoint + "/servers"))
                    .timeout(Duration.ofSeconds(8))
                    .header("Content-Type", "application/json")
                    .POST(HttpRequest.BodyPublishers.ofString(body, StandardCharsets.UTF_8))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 400) {
                throw new ProviderException("Nova 创建实例失败 HTTP " + resp.statusCode());
            }
        } catch (ProviderException e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderException("调用 Nova API 失败：" + e.getMessage(), e);
        }
    }
}
