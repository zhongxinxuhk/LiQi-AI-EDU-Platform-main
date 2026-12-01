package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

import java.util.List;

public record UserRolesUpdateRequest(
        List<AuthRole> roles
) {
}
