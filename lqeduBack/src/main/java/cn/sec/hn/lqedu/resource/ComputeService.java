package cn.sec.hn.lqedu.resource;

import org.springframework.stereotype.Service;

import java.util.List;
import java.util.Objects;

/**
 * 算力服务（第 7 期子束 1，管理端只读）。
 *
 * <p>数据来自 {@code sys_compute_node}（K8s 状态缓存 / 预留表）—— 本服务不制造任何
 * 数据：表为空时页面呈现空态并标注「未接入 K8s」，绝不回退到演示节点。汇总（在线数 /
 * 总卡数 / 任务数 / 平均利用率）全部由真实行推导。
 *
 * <p>鉴权沿用现有约定，由前端 BFF 层统一施加 {@code requireRole("admin")}。
 */
@Service
public class ComputeService {

    /**
     * 本模块尚未接入的能力。
     *
     * <p>由后端声明、前端原样呈现（与考试 / 竞赛 / 申请同构）：K8s 数据源未接入前，
     * 页面不能把「暂无节点」当成「集群健康」。
     */
    private static final List<String> NOT_INTEGRATED = List.of(
            "K8s 集群数据源：未接入 —— 节点与配额为预留结构（sys_compute_node / sys_quota），集群接入后自动切换数据源",
            "节点调度与运维（启停 / 下线 / 标签）：未接入（本页只读，操作入口不开放）",
            "配额发放与调整：未接入 —— 预留配额模型，随集群接入启用"
    );

    private final ComputeRepository repository;

    public ComputeService(ComputeRepository repository) {
        this.repository = repository;
    }

    /** 算力总览：节点列表 + 由真实行推导的汇总 + 未接入声明。 */
    public ComputeOverviewResponse overview() {
        List<ComputeNodeRecord> records = repository.listNodes();
        List<ComputeNodeResponse> nodes = records.stream()
                .map(ComputeService::toResponse)
                .toList();
        return new ComputeOverviewResponse(nodes, summarize(records), NOT_INTEGRATED);
    }

    private static ComputeSummaryResponse summarize(List<ComputeNodeRecord> records) {
        int totalNodes = records.size();
        int onlineNodes = (int) records.stream()
                .filter(record -> "ONLINE".equals(record.status()))
                .count();
        int totalGpus = records.stream().mapToInt(ComputeNodeRecord::gpuCount).sum();
        int runningTasks = records.stream().mapToInt(ComputeNodeRecord::runningTasks).sum();
        List<Integer> usages = records.stream()
                .map(ComputeNodeRecord::gpuUsagePercent)
                .filter(Objects::nonNull)
                .toList();
        Long avgGpuUsagePercent = usages.isEmpty()
                ? null
                : Math.round(usages.stream().mapToInt(Integer::intValue).average().orElse(0));
        return new ComputeSummaryResponse(totalNodes, onlineNodes, totalGpus, runningTasks, avgGpuUsagePercent);
    }

    private static ComputeNodeResponse toResponse(ComputeNodeRecord record) {
        return new ComputeNodeResponse(
                record.id(),
                record.nodeName(),
                record.displayName(),
                record.status(),
                record.gpuCount(),
                record.gpuUsagePercent(),
                record.memUsagePercent(),
                record.runningTasks(),
                record.updatedAt());
    }
}