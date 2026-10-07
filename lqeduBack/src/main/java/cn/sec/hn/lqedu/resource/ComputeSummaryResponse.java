package cn.sec.hn.lqedu.resource;

/**
 * 算力汇总：由真实节点行推导。
 *
 * <p>无节点时计数为 0；平均利用率为 null 表示「未定义」（没有任何用量样本），
 * 页面显示「—」而不是 0% —— 0% 会被误读为「全部空闲」。
 */
public record ComputeSummaryResponse(
        int totalNodes,
        int onlineNodes,
        int totalGpus,
        int runningTasks,
        Long avgGpuUsagePercent
) {
}