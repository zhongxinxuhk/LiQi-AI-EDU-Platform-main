package cn.sec.hn.lqedu.alert;

import java.util.List;

public record AlertPageResponse(
        List<AlertResponse> items,
        long total,
        int page,
        int pageSize
) {
}
