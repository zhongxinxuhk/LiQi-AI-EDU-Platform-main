package cn.sec.hn.lqedu.academic;

import java.util.List;
import java.util.UUID;

public record ClassMembersUpdateRequest(
        List<UUID> userIds,
        UUID operatorId
) {
}
