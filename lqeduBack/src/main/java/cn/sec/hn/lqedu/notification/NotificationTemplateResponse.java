package cn.sec.hn.lqedu.notification;

import java.time.OffsetDateTime;
import java.util.UUID;

public record NotificationTemplateResponse(
        UUID id,
        String code,
        String titleTemplate,
        String contentTemplate,
        String status,
        OffsetDateTime createdAt,
        OffsetDateTime updatedAt
) {
}