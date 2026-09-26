package cn.sec.hn.lqedu.lab;

import java.util.UUID;

public record DatasetUpsertRequest(
        String name,
        String scope,
        UUID courseId,
        String bucketRef,
        String description
) {
}