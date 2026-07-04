package cn.sec.hn.lqedu.workspace;

import java.time.OffsetDateTime;
import java.util.List;
import java.util.UUID;

public record WorkspaceSessionResponse(
        UUID sessionId,
        UUID userId,
        String labId,
        String status,
        OffsetDateTime expiresAt,
        List<WorkspaceToolResponse> tools
) {
}
