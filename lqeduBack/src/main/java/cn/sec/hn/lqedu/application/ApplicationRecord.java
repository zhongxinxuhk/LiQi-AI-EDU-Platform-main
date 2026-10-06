package cn.sec.hn.lqedu.application;

import java.time.OffsetDateTime;
import java.util.UUID;

/** 一条申请记录（学生本人视图）。 */
public record ApplicationRecord(
        UUID id,
        String title,
        ApplicationCategory category,
        ApplicationStatus status,
        OffsetDateTime createdAt
) {
}
