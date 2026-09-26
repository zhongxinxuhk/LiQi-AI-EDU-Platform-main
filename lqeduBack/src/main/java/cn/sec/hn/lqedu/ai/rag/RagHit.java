package cn.sec.hn.lqedu.ai.rag;

public record RagHit(
        String title,
        String content,
        int score
) {
}