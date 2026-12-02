package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.IdentityResponse;

import java.util.List;

public record UserPageResponse(
        List<IdentityResponse> items,
        long total,
        int page,
        int pageSize
) {
}
