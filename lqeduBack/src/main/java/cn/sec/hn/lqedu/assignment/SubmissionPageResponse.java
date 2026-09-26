package cn.sec.hn.lqedu.assignment;

import java.util.List;

public record SubmissionPageResponse(
        List<SubmissionResponse> items,
        long total,
        int page,
        int pageSize
) {
}