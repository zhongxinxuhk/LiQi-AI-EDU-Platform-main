package cn.sec.hn.lqedu.workspace;

import java.time.OffsetDateTime;
import java.util.UUID;

public record WorkspaceSessionRecord(
        UUID id,
        UUID userId,
        String labId,
        String status,
        String proxyBasePath,
        OffsetDateTime expiresAt
) {
}
