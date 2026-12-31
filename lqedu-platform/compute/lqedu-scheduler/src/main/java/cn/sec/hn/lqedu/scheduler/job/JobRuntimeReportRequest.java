package cn.sec.hn.lqedu.scheduler.job;

/**
 * Provisioner 回写作业运行态（PROVISIONING / RUNNING / FAILED / SUCCEEDED）[TD-6.4 / TD-6.5]。
 */
public record JobRuntimeReportRequest(
        String status,
        String instanceId,
        String workspaceUrl,
        String reason,
        String actor) {
}
