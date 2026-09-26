package cn.sec.hn.lqedu.ai.agent;

/** definition 为节点/边 JSON：{"nodes":["节点A","节点B"],"edges":[["节点A","节点B"]]} */
public record AgentFlowUpsertRequest(
        String name,
        String description,
        String definition,
        java.util.UUID courseId
) {
}