package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

import java.util.List;

public record AdminCreateUserRequest(
        String username,
        String password,
        List<AuthRole> roles,
        String displayNameZh,
        String displayNameEn,
        String avatarUrl,
        String mobile,
        String email,
        String departmentInfo,
        String identityNumber,
        String schoolName,
        String collegeName,
        String majorName
) {
}
