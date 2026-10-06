package cn.sec.hn.lqedu.alert;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AlertRecord(
        UUID id,
        AlertSeverity severity,
        String title,
        String source,
        AlertStatus status,
        UUID handledBy,
        String handledByName,
        String handleNote,
        OffsetDateTime handledAt,
        OffsetDateTime createdAt
) {
}
