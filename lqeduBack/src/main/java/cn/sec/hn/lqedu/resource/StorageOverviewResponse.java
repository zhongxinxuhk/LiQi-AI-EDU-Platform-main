package cn.sec.hn.lqedu.resource;

import java.util.List;

/** 存储总览响应（含「未接入」能力声明）。 */
public record StorageOverviewResponse(
        List<StorageBucketResponse> buckets,
        StorageSummaryResponse summary,
        List<String> notIntegrated
) {
}