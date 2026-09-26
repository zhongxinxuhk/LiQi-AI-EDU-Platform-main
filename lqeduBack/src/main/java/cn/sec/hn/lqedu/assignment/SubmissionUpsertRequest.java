package cn.sec.hn.lqedu.assignment;

public record SubmissionUpsertRequest(
        String content,
        String fileUrl
) {
}