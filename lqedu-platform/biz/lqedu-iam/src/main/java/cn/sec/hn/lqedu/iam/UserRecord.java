package cn.sec.hn.lqedu.iam;

import java.util.UUID;

public record UserRecord(
        UUID id,
        String username,
        String passwordHash,
        String passwordSalt,
        String passwordAlgo,
        String passwordSubject,
        String displayNameZh,
        String displayNameEn,
        String avatarUrl,
        String mobile,
        String email,
        String departmentInfo,
        String status
) {
}
