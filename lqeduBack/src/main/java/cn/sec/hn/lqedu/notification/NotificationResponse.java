package cn.sec.hn.lqedu.notification;

import java.time.OffsetDateTime;
import java.util.UUID;

public record NotificationResponse(
        UUID id,
        UUID recipientId,
        UUID senderId,
        String type,
        String title,
        String content,
        String link,
        OffsetDateTime readAt,
        OffsetDateTime createdAt,
        boolean unread
) {
}