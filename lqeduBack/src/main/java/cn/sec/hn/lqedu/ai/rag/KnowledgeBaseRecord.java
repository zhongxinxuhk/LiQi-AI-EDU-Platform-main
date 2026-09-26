package cn.sec.hn.lqedu.ai.rag;

import java.util.UUID;

public record KnowledgeBaseRecord(
        UUID id,
        String name,
        String scope,
        UUID courseId,
        UUID ownerId,
        String status,
        long documentCount,
        long chunkCount
) {
}