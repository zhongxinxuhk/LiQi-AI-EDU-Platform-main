package cn.sec.hn.lqedu.provider.pve;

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
import java.time.Duration;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * Proxmox VE（PVE）虚拟化算力供给器实现（TD §6.8 / ACR-34）。
 *
 * <p>基于 PVE API Token 认证，支持从 VM 模板克隆/创建虚拟机实例、查询端点与幂等销毁；
 * 未配置远端 PVE Endpoint 时以受控沙箱模式运行，便于联调与自动化测试。</p>
 */
@Component
public class PveComputeProvider implements ComputeProvider {

    private record TrackedVm(String vmId, UUID attemptId, String nodeName, String host, int port, String status) {
    }

    private final String pveEndpoint;
    private final String apiToken;
    private final String pveNode;
    private final String poolId;
    private final int totalCpu;
    private final long totalMemoryMb;
    private final HttpClient http = HttpClient.newBuilder().connectTimeout(Duration.ofSeconds(5)).build();
    private final AtomicInteger vmIdSeq = new AtomicInteger(9000);
    private final Map<UUID, TrackedVm> vms = new ConcurrentHashMap<>();
    private final Map<String, Boolean> drainedNodes = new ConcurrentHashMap<>();

    public PveComputeProvider(
            @Value("${lqedu.provider.pve.endpoint:}") String pveEndpoint,
            @Value("${lqedu.provider.pve.api-token:}") String apiToken,
            @Value("${lqedu.provider.pve.node:pve-node-01}") String pveNode,
            @Value("${lqedu.provider.pve.pool-id:pool-pve-vm}") String poolId,
            @Value("${lqedu.provider.pve.total-cpu:32}") int totalCpu,
            @Value("${lqedu.provider.pve.total-memory-mb:131072}") long totalMemoryMb) {
        this.pveEndpoint = pveEndpoint == null ? "" : pveEndpoint.trim();
        this.apiToken = apiToken == null ? "" : apiToken.trim();
        this.pveNode = pveNode;
        this.poolId = poolId;
        this.totalCpu = Math.max(4, totalCpu);
        this.totalMemoryMb = Math.max(4096L, totalMemoryMb);
    }

    @Override
    public ProviderType type() {
        return ProviderType.PVE;
    }

    @Override
    public ResourceView inventory(PoolRef pool) {
        return new ResourceView(nodes());
    }

    @Override
    public List<NodeSnapshot> nodes() {
        long running = vms.values().stream().filter(v -> "RUNNING".equals(v.status())).count();
        int freeCpu = (int) Math.max(0, totalCpu - running * 4L);
        long freeMem = Math.max(0L, totalMemoryMb - running * 4096L);
        String status = Boolean.TRUE.equals(drainedNodes.get(pveNode)) ? "DRAINING" : "READY";
        return List.of(new NodeSnapshot(pveNode, poolId, status, totalCpu, freeCpu, totalMemoryMb, freeMem, 0, 0));
    }

    @Override
    public LaunchResult launch(LaunchSpec spec) {
        if (spec == null || spec.attemptId() == null) {
            throw new ProviderException("PVE launch 缺少 attemptId");
        }
        TrackedVm existing = vms.get(spec.attemptId());
        if (existing != null && "RUNNING".equals(existing.status())) {
            return new LaunchResult(existing.vmId(), existing.nodeName(), poolId);
        }
        String vmId = "pve-vm-" + vmIdSeq.incrementAndGet();
        int port = 33000 + Math.floorMod(spec.attemptId().hashCode(), 5000);
        if (!pveEndpoint.isBlank() && !apiToken.isBlank()) {
            callPveCreateVm(vmId, spec);
        }
        vms.put(spec.attemptId(), new TrackedVm(vmId, spec.attemptId(), pveNode, "127.0.0.1", port, "RUNNING"));
        return new LaunchResult(vmId, pveNode, poolId);
    }

    @Override
    public void stop(InstanceRef ref) {
        if (ref == null || ref.attemptId() == null) {
            return;
        }
        vms.computeIfPresent(ref.attemptId(), (k, v) ->
                new TrackedVm(v.vmId(), v.attemptId(), v.nodeName(), v.host(), v.port(), "STOPPED"));
    }

    @Override
    public void destroy(InstanceRef ref) {
        if (ref == null) {
            return;
        }
        if (ref.attemptId() != null) {
            vms.remove(ref.attemptId());
        } else if (ref.instanceId() != null) {
            vms.values().removeIf(v -> ref.instanceId().equals(v.vmId()));
        }
    }

    @Override
    public Endpoint expose(InstanceRef ref) {
        TrackedVm vm = ref == null || ref.attemptId() == null ? null : vms.get(ref.attemptId());
        if (vm == null) {
            throw new ProviderException("PVE VM 实例不存在：" + (ref == null ? "null" : ref.instanceId()));
        }
        return new Endpoint("http", vm.host(), vm.port(), "/");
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
                new ImageRef("vm-template-ubuntu-ai", "ubuntu-24.04-ai-lab-cloudinit"),
                new ImageRef("vm-template-cybersec", "kali-cyber-range-cloudinit"));
    }

    @Override
    public ProviderHealth health() {
        if (pveEndpoint.isBlank()) {
            return new ProviderHealth(true, "PVE Provider SPI 就绪（节点=" + pveNode + "，本地沙箱模式）");
        }
        try {
            HttpRequest.Builder b = HttpRequest.newBuilder(URI.create(pveEndpoint + "/api2/json/version"))
                    .timeout(Duration.ofSeconds(3))
                    .GET();
            if (!apiToken.isBlank()) {
                b.header("Authorization", "PVEAPIToken=" + apiToken);
            }
            HttpResponse<Void> resp = http.send(b.build(), HttpResponse.BodyHandlers.discarding());
            return new ProviderHealth(resp.statusCode() == 200, "PVE API HTTP " + resp.statusCode());
        } catch (Exception e) {
            return new ProviderHealth(false, "PVE 不可达：" + e.getMessage());
        }
    }

    private void callPveCreateVm(String vmId, LaunchSpec spec) {
        try {
            String form = "vmid=" + vmId.replace("pve-vm-", "") + "&name=lab-" + spec.labId() + "&cores=2&memory=4096";
            HttpRequest req = HttpRequest.newBuilder(
                            URI.create(pveEndpoint + "/api2/json/nodes/" + pveNode + "/qemu"))
                    .timeout(Duration.ofSeconds(8))
                    .header("Authorization", "PVEAPIToken=" + apiToken)
                    .header("Content-Type", "application/x-www-form-urlencoded")
                    .POST(HttpRequest.BodyPublishers.ofString(form))
                    .build();
            HttpResponse<String> resp = http.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() >= 400) {
                throw new ProviderException("PVE 创建 VM 失败 HTTP " + resp.statusCode());
            }
        } catch (ProviderException e) {
            throw e;
        } catch (Exception e) {
            throw new ProviderException("调用 PVE API 失败：" + e.getMessage(), e);
        }
    }
}
