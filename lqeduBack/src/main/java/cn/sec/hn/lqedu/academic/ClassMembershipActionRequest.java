package cn.sec.hn.lqedu.academic;

import java.util.UUID;

public record ClassMembershipActionRequest(
        UUID operatorId,
        String responseMessage
) {
}
