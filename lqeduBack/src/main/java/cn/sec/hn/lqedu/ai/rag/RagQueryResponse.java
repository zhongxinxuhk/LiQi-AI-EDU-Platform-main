package cn.sec.hn.lqedu.ai.rag;

import java.util.List;

public record RagQueryResponse(
        String answer,
        List<RagHit> hits
) {
}