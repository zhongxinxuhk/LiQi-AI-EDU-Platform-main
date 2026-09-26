package cn.sec.hn.lqedu.lab;

import java.util.List;

public record ExperimentTemplatePageResponse(
        List<ExperimentTemplateResponse> items,
        long total,
        int page,
        int pageSize
) {
}