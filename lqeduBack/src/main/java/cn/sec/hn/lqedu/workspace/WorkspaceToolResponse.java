package cn.sec.hn.lqedu.workspace;

import java.util.List;

public record WorkspaceToolResponse(
        String key,
        String label,
        String title,
        String src,
        String healthcheckUrl,
        int timeoutMs,
        String statusLabel,
        String statusTone,
        List<WorkspaceResourceResponse> resources
) {
}
