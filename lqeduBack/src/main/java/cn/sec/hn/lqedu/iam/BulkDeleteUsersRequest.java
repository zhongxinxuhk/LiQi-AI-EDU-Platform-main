package cn.sec.hn.lqedu.iam;

import java.util.List;
import java.util.UUID;

public record BulkDeleteUsersRequest(
        List<UUID> userIds
) {
}
