package cn.sec.hn.lqedu.academic;

import java.util.List;

public record ClassStudentPageResponse(
        List<ClassStudentRecord> items,
        long total,
        int page,
        int pageSize,
        ClassStudentStats stats
) {
}