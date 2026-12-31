package cn.sec.hn.lqedu.provider;

import cn.sec.hn.lqedu.provider.openstack.OpenStackComputeProvider;
import cn.sec.hn.lqedu.provider.pve.PveComputeProvider;
import cn.sec.hn.lqedu.provisioner.bridge.ProviderController;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.List;
import java.util.Map;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.assertj.core.api.Assertions.assertThatThrownBy;

/**
 * 异构算力供给器 SPI（OpenStack / PVE）与多云注册表测试（ACR-32 / ACR-34）。
 */
class HeterogeneousProviderTest {

    @Test
    @DisplayName("ACR-32：OpenStack Provider 支持 AZ GPU 视图、按 attemptId 幂等拉起与销毁")
    void openStackProviderLifecycleAndIdempotency() {
        OpenStackComputeProvider provider = new OpenStackComputeProvider(
                "", "", "az-gpu-01", "pool-openstack-gpu", 64, 262144L, 8);

        assertThat(provider.type()).isEqualTo(ProviderType.OPENSTACK);
        assertThat(provider.health().healthy()).isTrue();
        assertThat(provider.images()).isNotEmpty();

        List<NodeSnapshot> before = provider.nodes();
        assertThat(before).hasSize(1);
        assertThat(before.get(0).nodeId()).isEqualTo("az-gpu-01");
        assertThat(before.get(0).freeGpuCount()).isEqualTo(8);

        UUID attemptId = UUID.randomUUID();
        LaunchSpec spec = new LaunchSpec(attemptId, UUID.randomUUID(), UUID.randomUUID(),
                "lab-llm-train", "pytorch:2.4-cuda12.4-jupyter", "/api/workspaces/1/proxy/jupyter");

        LaunchResult first = provider.launch(spec);
        LaunchResult second = provider.launch(spec);
        assertThat(first.instanceId()).startsWith("os-nova-");
        assertThat(second.instanceId()).isEqualTo(first.instanceId());
        assertThat(provider.nodes().get(0).freeGpuCount()).isEqualTo(7);

        Endpoint ep = provider.expose(new InstanceRef("OPENSTACK", first.instanceId(), attemptId));
        assertThat(ep.scheme()).isEqualTo("http");
        assertThat(ep.port()).isGreaterThan(0);

        provider.destroy(new InstanceRef("OPENSTACK", first.instanceId(), attemptId));
        assertThat(provider.nodes().get(0).freeGpuCount()).isEqualTo(8);
    }

    @Test
    @DisplayName("ACR-34：PVE Provider 支持 VM 模板拉起、端点暴露、排空与销毁")
    void pveProviderLifecycle() {
        PveComputeProvider provider = new PveComputeProvider(
                "", "", "pve-node-01", "pool-pve-vm", 32, 131072L);

        assertThat(provider.type()).isEqualTo(ProviderType.PVE);
        assertThat(provider.health().healthy()).isTrue();
        assertThat(provider.images()).hasSize(2);

        UUID attemptId = UUID.randomUUID();
        LaunchResult vm = provider.launch(new LaunchSpec(
                attemptId, UUID.randomUUID(), UUID.randomUUID(),
                "lab-cyber-vm", "ubuntu-24.04-ai-lab-cloudinit", "/api/workspaces/2/proxy/vnc"));
        assertThat(vm.instanceId()).startsWith("pve-vm-");
        assertThat(provider.nodes().get(0).freeCpuCores()).isEqualTo(28);

        Endpoint ep = provider.expose(new InstanceRef("PVE", vm.instanceId(), attemptId));
        assertThat(ep.host()).isEqualTo("127.0.0.1");

        provider.drain(new NodeRef("pve-node-01"));
        assertThat(provider.nodes().get(0).status()).isEqualTo("DRAINING");

        provider.destroy(new InstanceRef("PVE", vm.instanceId(), attemptId));
        assertThat(provider.nodes().get(0).freeCpuCores()).isEqualTo(32);
    }

    @Test
    @DisplayName("ComputeProviderRegistry 与 ProviderController 按类型零分支分发异构供给器")
    void registryAndControllerDispatchHeterogeneousProviders() {
        OpenStackComputeProvider os = new OpenStackComputeProvider(
                "", "", "az-gpu-01", "pool-openstack-gpu", 64, 262144L, 8);
        PveComputeProvider pve = new PveComputeProvider(
                "", "", "pve-node-01", "pool-pve-vm", 32, 131072L);

        ComputeProviderRegistry registry = new ComputeProviderRegistry(List.of(os, pve));
        ProviderController controller = new ProviderController(registry);

        assertThat(controller.list()).hasSize(2);

        UUID attemptId = UUID.randomUUID();
        Map<String, Object> launched = controller.launch("OPENSTACK",
                new ProviderController.ProviderLaunchRequest(
                        attemptId, UUID.randomUUID(), UUID.randomUUID(), "lab-gpu", "pytorch:2.4"));
        assertThat(launched.get("provider")).isEqualTo("OPENSTACK");
        assertThat(String.valueOf(launched.get("instanceId"))).startsWith("os-nova-");

        assertThat(controller.destroy("OPENSTACK", attemptId).getStatusCode().value()).isEqualTo(204);
        assertThatThrownBy(() -> registry.require("UNKNOWN_CLOUD"))
                .isInstanceOf(cn.sec.hn.lqedu.common.error.ApiException.class);
    }
}
