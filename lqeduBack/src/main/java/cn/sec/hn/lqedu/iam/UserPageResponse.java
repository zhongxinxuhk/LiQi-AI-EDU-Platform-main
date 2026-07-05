package cn.sec.hn.lqedu.iam;

import java.util.List;

public record UserPageResponse(
        List<IdentityResponse> items,
        long total,
        int page,
        int pageSize
) {
}
