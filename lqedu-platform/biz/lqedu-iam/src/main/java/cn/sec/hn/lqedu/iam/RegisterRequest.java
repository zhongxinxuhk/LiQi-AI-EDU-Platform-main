package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

public record RegisterRequest(
        String username,
        String password,
        AuthRole role,
        String displayNameZh,
        String displayNameEn,
        String mobile,
        String email,
        String emailCode,
        String schoolName,
        String collegeName,
        String majorName
) {
}
