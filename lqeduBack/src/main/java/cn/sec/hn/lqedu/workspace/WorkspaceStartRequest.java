package cn.sec.hn.lqedu.workspace;

import java.util.UUID;

public record WorkspaceStartRequest(
        UUID userId,
        String labId,
        String workbenchType
) {
}
