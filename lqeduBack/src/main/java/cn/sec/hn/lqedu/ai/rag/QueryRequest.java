package cn.sec.hn.lqedu.ai.rag;

public record QueryRequest(
        String question,
        Integer topK
) {
}