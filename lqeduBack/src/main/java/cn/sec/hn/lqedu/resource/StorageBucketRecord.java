package cn.sec.hn.lqedu.resource;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 一条存储桶记录（`sys_storage_bucket`，按 bucket 维度预留）。字节数未知时为 null。 */
public record StorageBucketRecord(
        UUID id,
        String bucketName,
        String displayName,
        Long totalBytes,
        Long usedBytes,
        Long objectCount,
        OffsetDateTime updatedAt
) {
}