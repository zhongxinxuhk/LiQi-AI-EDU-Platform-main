package cn.sec.hn.lqedu.notification;

import java.util.List;
import java.util.UUID;

/** 通知发送请求：三种目标方式可组合，最终展开为收件人集合。 */
public record NotificationSendRequest(
        String type,
        String title,
        String content,
        String link,
        List<UUID> userIds,
        List<UUID> classIds,
        List<UUID> courseIds
) {
}