package cn.sec.hn.lqedu.resource;

import org.junit.jupiter.api.Test;
import org.junit.jupiter.api.extension.ExtendWith;
import org.mockito.InjectMocks;
import org.mockito.Mock;
import org.mockito.junit.jupiter.MockitoExtension;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

import static org.assertj.core.api.Assertions.assertThat;
import static org.mockito.Mockito.when;

@ExtendWith(MockitoExtension.class)
class ComputeServiceTest {

    @Mock
    private ComputeRepository repository;

    @InjectMocks
    private ComputeService service;

    private static ComputeNodeRecord node(String name, String status, int gpuCount,
                                          Integer gpuUsage, Integer memUsage, int tasks) {
        return new ComputeNodeRecord(UUID.randomUUID(), name, "冒烟·" + name, status,
                gpuCount, gpuUsage, memUsage, tasks, OffsetDateTime.now());
    }

    @Test
    void overview_mapsNodesAndComputesSummaryFromRealRows() {
        when(repository.listNodes()).thenReturn(List.of(
                node("gpu-a", "ONLINE", 4, 85, 72, 12),
                node("gpu-b", "ONLINE", 2, 62, 58, 8),
                node("gpu-c", "OFFLINE", 4, null, null, 0)));

        ComputeOverviewResponse response = service.overview();

        assertThat(response.nodes()).hasSize(3);
        ComputeNodeResponse first = response.nodes().get(0);
        assertThat(first.nodeName()).isEqualTo("gpu-a");
        assertThat(first.displayName()).isEqualTo("冒烟·gpu-a");
        assertThat(first.status()).isEqualTo("ONLINE");
        assertThat(first.gpuCount()).isEqualTo(4);
        assertThat(first.gpuUsagePercent()).isEqualTo(85);
        assertThat(first.memUsagePercent()).isEqualTo(72);
        assertThat(first.runningTasks()).isEqualTo(12);
        assertThat(first.updatedAt()).isNotNull();
        assertThat(response.nodes().get(2).gpuUsagePercent()).isNull();

        ComputeSummaryResponse summary = response.summary();
        assertThat(summary.totalNodes()).isEqualTo(3);
        assertThat(summary.onlineNodes()).isEqualTo(2);
        assertThat(summary.totalGpus()).isEqualTo(10);
        assertThat(summary.runningTasks()).isEqualTo(20);
        assertThat(summary.avgGpuUsagePercent()).isEqualTo(74L);
    }

    @Test
    void overview_emptyTableYieldsZerosAndUndefinedAverage() {
        when(repository.listNodes()).thenReturn(List.of());

        ComputeOverviewResponse response = service.overview();

        assertThat(response.nodes()).isEmpty();
        assertThat(response.summary().totalNodes()).isZero();
        assertThat(response.summary().onlineNodes()).isZero();
        assertThat(response.summary().totalGpus()).isZero();
        assertThat(response.summary().runningTasks()).isZero();
        assertThat(response.summary().avgGpuUsagePercent()).isNull();
    }

    @Test
    void overview_averageIgnoresNodesWithoutUsageSample() {
        when(repository.listNodes()).thenReturn(List.of(
                node("gpu-a", "ONLINE", 4, 50, 40, 1),
                node("gpu-b", "OFFLINE", 4, null, null, 0)));

        assertThat(service.overview().summary().avgGpuUsagePercent()).isEqualTo(50L);
    }

    @Test
    void overview_declaresUnintegratedCapabilities() {
        when(repository.listNodes()).thenReturn(List.of());

        ComputeOverviewResponse response = service.overview();

        assertThat(response.notIntegrated()).hasSize(3);
        assertThat(response.notIntegrated()).allSatisfy(item -> assertThat(item).contains("未接入"));
    }
}