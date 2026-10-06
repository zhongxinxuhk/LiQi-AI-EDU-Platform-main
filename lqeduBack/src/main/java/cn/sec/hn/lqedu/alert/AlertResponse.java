package cn.sec.hn.lqedu.alert;

import java.time.OffsetDateTime;
import java.util.UUID;

public record AlertResponse(
        UUID id,
        String severity,
        String title,
        String source,
        String status,
        String handledByName,
        String handleNote,
        OffsetDateTime handledAt,
        OffsetDateTime createdAt
) {
}
