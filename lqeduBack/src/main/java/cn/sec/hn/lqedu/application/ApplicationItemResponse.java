package cn.sec.hn.lqedu.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 单条申请响应。{@code category} / {@code status} 为枚举名。 */
public record ApplicationItemResponse(
        UUID id,
        String title,
        String category,
        String status,
        OffsetDateTime createdAt
) {
}
