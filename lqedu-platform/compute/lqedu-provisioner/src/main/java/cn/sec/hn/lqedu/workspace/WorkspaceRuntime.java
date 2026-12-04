package cn.sec.hn.lqedu.workspace;

import java.time.OffsetDateTime;
import java.util.UUID;

public record WorkspaceRuntime(
        UUID sessionId,
        String provider,
        String instanceId,
        String endpointHost,
        int endpointPort,
        String basePath,
        String status,
        String lastError,
        OffsetDateTime expiresAt
) {
}
