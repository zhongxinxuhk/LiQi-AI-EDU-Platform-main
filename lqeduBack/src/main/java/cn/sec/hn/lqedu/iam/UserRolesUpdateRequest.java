package cn.sec.hn.lqedu.iam;

import java.util.List;

public record UserRolesUpdateRequest(
        List<AuthRole> roles
) {
}
