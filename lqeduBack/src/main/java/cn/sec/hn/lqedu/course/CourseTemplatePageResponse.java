package cn.sec.hn.lqedu.course;

import java.util.List;

public record CourseTemplatePageResponse(
        List<CourseTemplateResponse> items,
        long total,
        int page,
        int pageSize
) {
}
