package cn.sec.hn.lqedu.nodeagent;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.nio.charset.StandardCharsets;
import java.util.Optional;
import java.util.concurrent.TimeUnit;

/**
 * NVIDIA GPU 真卡实时遥测探针：
 * 调用 {@code nvidia-smi --query-gpu=name,memory.total,memory.used,utilization.gpu --format=csv,noheader,nounits}
 * 获取物理卡数量、型号及在用卡数；在无 NVIDIA 驱动的宿主机（CPU 节点 / macOS）上优雅返回 empty 并回退到配置值。
 */
@Component
public class GpuTelemetryProbe {

    public record GpuSnapshot(int totalGpus, int usedGpus, String gpuModel) {}

    private final boolean enabled;
    private final String nvidiaSmiCommand;

    public GpuTelemetryProbe(
            @Value("${lqedu.node-agent.gpu-probe.enabled:true}") boolean enabled,
            @Value("${lqedu.node-agent.gpu-probe.command:nvidia-smi}") String nvidiaSmiCommand
    ) {
        this.enabled = enabled;
        this.nvidiaSmiCommand = nvidiaSmiCommand;
    }

    public Optional<GpuSnapshot> probe() {
        if (!enabled) {
            return Optional.empty();
        }
        try {
            Process proc = new ProcessBuilder(
                    nvidiaSmiCommand,
                    "--query-gpu=name,memory.total,memory.used,utilization.gpu",
                    "--format=csv,noheader,nounits"
            ).redirectErrorStream(true).start();
            boolean finished = proc.waitFor(3, TimeUnit.SECONDS);
            if (!finished) {
                proc.destroyForcibly();
                return Optional.empty();
            }
            if (proc.exitValue() != 0) {
                return Optional.empty();
            }
            String out = new String(proc.getInputStream().readAllBytes(), StandardCharsets.UTF_8);
            return parseNvidiaSmiCsv(out);
        } catch (Exception ignored) {
            return Optional.empty();
        }
    }

    public static Optional<GpuSnapshot> parseNvidiaSmiCsv(String csv) {
        if (csv == null || csv.isBlank()) {
            return Optional.empty();
        }
        int total = 0;
        int used = 0;
        String firstModel = null;
        for (String rawLine : csv.lines().toList()) {
            String line = rawLine.trim();
            if (line.isEmpty()) continue;
            String[] parts = line.split(",");
            if (parts.length < 4) continue;
            String model = parts[0].trim();
            long memUsedMb = parseLongSafe(parts[2].trim());
            long utilPct = parseLongSafe(parts[3].trim());
            if (firstModel == null && !model.isEmpty()) {
                firstModel = model;
            }
            total++;
            if (utilPct >= 15 || memUsedMb >= 512) {
                used++;
            }
        }
        if (total == 0) {
            return Optional.empty();
        }
        return Optional.of(new GpuSnapshot(total, used, firstModel == null ? "NVIDIA-GPU" : firstModel));
    }

    private static long parseLongSafe(String s) {
        try {
            return Long.parseLong(s.replaceAll("[^0-9]", ""));
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }
}
