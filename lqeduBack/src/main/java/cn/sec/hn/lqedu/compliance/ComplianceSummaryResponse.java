package cn.sec.hn.lqedu.compliance;

public record ComplianceSummaryResponse(
        long passed,
        long partial,
        long inProgress,
        long total,
        Long ratePercent
) {
}
