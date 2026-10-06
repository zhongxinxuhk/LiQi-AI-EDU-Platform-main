package cn.sec.hn.lqedu.compliance;

public record ComplianceSummaryRecord(
        long passed,
        long partial,
        long inProgress,
        long total
) {
}
