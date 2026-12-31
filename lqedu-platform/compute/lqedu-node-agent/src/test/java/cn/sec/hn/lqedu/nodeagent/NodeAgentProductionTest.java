package cn.sec.hn.lqedu.nodeagent;

import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.util.Optional;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertEquals;
import static org.junit.jupiter.api.Assertions.assertTrue;

class NodeAgentProductionTest {

    @Test
    @DisplayName("真实 nvidia-smi 多卡 CSV 解析：准确识别卡型、总卡数与在用卡数")
    void parsesMultiGpuNvidiaSmiCsv() {
        String sampleCsv = """
                NVIDIA A100-SXM4-80GB, 81920, 42100, 78
                NVIDIA A100-SXM4-80GB, 81920, 128, 0
                """;
        Optional<GpuTelemetryProbe.GpuSnapshot> snap = GpuTelemetryProbe.parseNvidiaSmiCsv(sampleCsv);
        assertTrue(snap.isPresent());
        assertEquals(2, snap.get().totalGpus());
        assertEquals(1, snap.get().usedGpus());
        assertEquals("NVIDIA A100-SXM4-80GB", snap.get().gpuModel());
    }

    @Test
    @DisplayName("NodeAgent 重启后按 Docker 标签自动重新接管存活容器")
    void adoptsSurvivingManagedContainersOnReconcile() {
        NodeWorkloadManager manager = new NodeWorkloadManager("SIMULATED", "docker", "127.0.0.1");
        UUID attemptId = UUID.randomUUID();
        UUID jobId = UUID.randomUUID();
        String psOutput = "abc123def456|lqedu-jupyter:latest|" + attemptId + "|" + jobId + "|dl-lab-01\n";

        int adopted = manager.adoptReconciledLines(psOutput);
        assertEquals(1, adopted);
        NodeWorkloadManager.WorkloadRecord rec = manager.get(attemptId);
        assertEquals("abc123def456", rec.instanceId());
        assertEquals("RUNNING", rec.status());
        assertEquals("dl-lab-01", rec.labId());
    }
}
