package cn.sec.hn.lqedu.resource;

/**
 * 存储汇总：由真实桶行推导。
 *
 * <p>字节数为 unknown 的行（NULL）不计入分子 / 分母 —— 未知 != 0；总容量为 0 时
 * 使用率为 null，页面显示「—」而不是 0%。
 */
public record StorageSummaryResponse(
        long totalBytes,
        long usedBytes,
        long availableBytes,
        Long usagePercent
) {
}