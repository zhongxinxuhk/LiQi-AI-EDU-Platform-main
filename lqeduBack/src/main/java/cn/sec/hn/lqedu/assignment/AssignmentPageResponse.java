package cn.sec.hn.lqedu.assignment;

import java.util.List;

public record AssignmentPageResponse(
        List<AssignmentResponse> items,
        long total,
        int page,
        int pageSize
) {
}