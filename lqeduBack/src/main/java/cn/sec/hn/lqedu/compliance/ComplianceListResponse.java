package cn.sec.hn.lqedu.compliance;

import java.util.List;

public record ComplianceListResponse(
        List<ComplianceItemResponse> items,
        long total
) {
}
