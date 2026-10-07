package cn.sec.hn.lqedu.resource;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 单条存储桶响应。字节数 / 对象数未知时为 null（页面显示「—」，未知 != 0）。 */
public record StorageBucketResponse(
        UUID id,
        String bucketName,
        String displayName,
        Long totalBytes,
        Long usedBytes,
        Long objectCount,
        OffsetDateTime updatedAt
) {
}