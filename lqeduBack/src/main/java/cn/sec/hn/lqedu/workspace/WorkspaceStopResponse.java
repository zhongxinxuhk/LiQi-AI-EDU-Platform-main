package cn.sec.hn.lqedu.workspace;

import java.util.UUID;

public record WorkspaceStopResponse(
        boolean ok,
        UUID sessionId,
        String status
) {
}
