package cn.sec.hn.lqedu.academic;

import java.util.List;

public record ClassPageResponse(
        List<ClassResponse> items,
        long total,
        int page,
        int pageSize
) {
}
