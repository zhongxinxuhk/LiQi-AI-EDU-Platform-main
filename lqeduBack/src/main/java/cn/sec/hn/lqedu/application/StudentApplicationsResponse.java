package cn.sec.hn.lqedu.application;

import java.util.List;
import java.util.UUID;

/** 学生申请列表响应（含「未接入」能力声明）。 */
public record StudentApplicationsResponse(
        UUID studentId,
        List<ApplicationItemResponse> applications,
        List<String> notIntegrated
) {
}
