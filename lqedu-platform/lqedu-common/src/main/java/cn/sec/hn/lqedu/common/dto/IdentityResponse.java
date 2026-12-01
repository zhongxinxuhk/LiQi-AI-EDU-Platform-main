package cn.sec.hn.lqedu.common.dto;

import java.util.List;
import java.util.UUID;

public record IdentityResponse(
        UUID userId,
        String username,
        List<AuthRole> roles,
        List<ExternalIdentityResponse> externalIdentities,
        UserProfileResponse profile,
        String status,
        boolean rootAdmin,
        boolean passwordConfigured
) {
}
