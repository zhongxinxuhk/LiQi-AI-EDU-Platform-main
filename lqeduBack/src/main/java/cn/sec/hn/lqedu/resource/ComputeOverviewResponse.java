package cn.sec.hn.lqedu.resource;

import java.util.List;

/** 算力总览响应（含「未接入」能力声明）。 */
public record ComputeOverviewResponse(
        List<ComputeNodeResponse> nodes,
        ComputeSummaryResponse summary,
        List<String> notIntegrated
) {
}