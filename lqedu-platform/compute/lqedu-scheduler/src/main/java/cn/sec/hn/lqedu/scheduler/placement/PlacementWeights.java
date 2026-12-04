package cn.sec.hn.lqedu.scheduler.placement;

import java.util.Locale;

/**
 * 适配得分权重 [TD-6.3]。
 *
 * <p>教学实验默认 (0.45, 0.25, 0.20, 0.10)，科研训练 (0.40, 0.30, 0.10, 0.20)。
 */
public record PlacementWeights(
        double utilization,
        double fragmentation,
        double affinity,
        double risk) {

    public static final PlacementWeights TEACHING = new PlacementWeights(0.45, 0.25, 0.20, 0.10);
    public static final PlacementWeights RESEARCH = new PlacementWeights(0.40, 0.30, 0.10, 0.20);

    public static PlacementWeights forJobType(String jobType) {
        String type = jobType == null ? "" : jobType.toUpperCase(Locale.ROOT);
        return type.contains("RESEARCH") || type.contains("TRAIN") ? RESEARCH : TEACHING;
    }
}
