package cn.sec.hn.lqedu.scheduler.placement;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.scheduler.job.SchedJob;
import cn.sec.hn.lqedu.scheduler.resource.NodeResourceView;
import cn.sec.hn.lqedu.scheduler.resource.ResourceViewService;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;
import tools.jackson.core.JacksonException;
import tools.jackson.databind.ObjectMapper;

import java.time.Instant;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

/**
 * 放置决策：从新鲜、READY 且有容量的节点中按适配得分选择 [TD-6.1 / TD-6.3]。
 */
@Service
public class PlacementService {

    private final ResourceViewService views;
    private final PlacementDecisionRepository decisions;
    private final ObjectMapper objectMapper;

    public PlacementService(ResourceViewService views, PlacementDecisionRepository decisions,
                            ObjectMapper objectMapper) {
        this.views = views;
        this.decisions = decisions;
        this.objectMapper = objectMapper;
    }

    @Transactional
    public PlacementChoice place(SchedJob job, Instant now) {
        List<NodeResourceView> candidates = views.freshReady().stream()
                .filter(view -> view.hasCapacity(job))
                .toList();
        if (candidates.isEmpty()) {
            throw new ApiException(HttpStatus.CONFLICT,
                    "没有满足资源需求的可用节点（CPU/内存/GPU 或心跳过期）。");
        }

        PlacementWeights weights = PlacementWeights.forJobType(job.jobType());
        List<ScoredNode> scored = new ArrayList<>();
        for (NodeResourceView candidate : candidates) {
            scored.add(new ScoredNode(candidate,
                    PlacementScorer.score(job, candidate, weights)));
        }
        ScoredNode best = scored.stream()
                .max(Comparator.comparingDouble((ScoredNode item) -> item.score().score())
                        .thenComparing(item -> item.node().nodeId(), Comparator.reverseOrder()))
                .orElseThrow();

        String detail = detail(job, weights, scored, best.node().nodeId());
        PlacementDecision decision = new PlacementDecision(
                UUID.randomUUID(), job.id(), best.node().nodeId(), best.node().poolId(),
                best.score().score(), scored.size(), detail, now);
        decisions.insert(decision);
        return new PlacementChoice(decision.id(), decision.nodeId(), decision.poolId(),
                decision.score(), decision.candidateCount());
    }

    public PlacementDecisionView latest(UUID jobId) {
        PlacementDecision decision = decisions.findLatestByJob(jobId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业尚无放置决策。"));
        try {
            return new PlacementDecisionView(decision.id(), decision.jobId(), decision.nodeId(),
                    decision.poolId(), decision.score(), decision.candidateCount(),
                    objectMapper.readTree(decision.scoreDetail()), decision.createdAt());
        } catch (JacksonException error) {
            throw new IllegalStateException("无法解析放置决策明细", error);
        }
    }

    public List<PlacementDecision> history(UUID jobId) {
        return decisions.findByJob(jobId);
    }

    private String detail(SchedJob job, PlacementWeights weights, List<ScoredNode> scored,
                          String selectedNodeId) {
        Map<String, Object> root = new LinkedHashMap<>();
        root.put("jobId", job.id().toString());
        root.put("jobType", job.jobType());
        root.put("weights", Map.of(
                "utilization", weights.utilization(),
                "fragmentation", weights.fragmentation(),
                "affinity", weights.affinity(),
                "risk", weights.risk()));
        root.put("candidateCount", scored.size());
        root.put("selectedNodeId", selectedNodeId);
        List<Map<String, Object>> candidates = new ArrayList<>();
        scored.stream()
                .sorted(Comparator.comparing(item -> item.node().nodeId()))
                .forEach(item -> {
                    NodeResourceView node = item.node();
                    PlacementScore score = item.score();
                    Map<String, Object> candidate = new LinkedHashMap<>();
                    candidate.put("nodeId", node.nodeId());
                    candidate.put("poolId", node.poolId());
                    candidate.put("score", score.score());
                    candidate.put("utilization", score.utilization());
                    candidate.put("fragmentation", score.fragmentation());
                    candidate.put("affinity", score.affinity());
                    candidate.put("risk", score.risk());
                    candidate.put("freeCpuCores", node.freeCpuCores());
                    candidate.put("freeMemoryMb", node.freeMemoryMb());
                    candidate.put("freeGpuCount", node.freeGpuCount());
                    candidates.add(candidate);
                });
        root.put("candidates", candidates);
        try {
            return objectMapper.writeValueAsString(root);
        } catch (JacksonException error) {
            throw new IllegalStateException("无法序列化放置决策明细", error);
        }
    }

    private record ScoredNode(NodeResourceView node, PlacementScore score) {
    }
}
