package cn.sec.hn.lqedu.notification;

import java.util.List;

public record NotificationPageResponse(
        List<NotificationResponse> items,
        long total,
        int page,
        int pageSize
) {
}