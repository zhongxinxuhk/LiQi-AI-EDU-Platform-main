package cn.sec.hn.lqedu.course;

import java.util.List;

public record CourseResourcePageResponse(
        List<CourseResourceResponse> items,
        long total,
        int page,
        int pageSize
) {
}