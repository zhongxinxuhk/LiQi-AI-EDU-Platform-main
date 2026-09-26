package cn.sec.hn.lqedu.course;

import java.util.List;

public record CoursePageResponse(
        List<CourseResponse> items,
        long total,
        int page,
        int pageSize
) {
}