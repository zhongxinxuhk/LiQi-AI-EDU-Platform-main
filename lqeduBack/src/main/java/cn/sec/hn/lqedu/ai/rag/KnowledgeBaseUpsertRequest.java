package cn.sec.hn.lqedu.ai.rag;

import java.util.UUID;

public record KnowledgeBaseUpsertRequest(
        String name,
        String scope,
        UUID courseId
) {
}