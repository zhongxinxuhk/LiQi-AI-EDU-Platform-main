package cn.sec.hn.lqedu.academic;

import java.util.UUID;

public record ClassJoinRequest(
        UUID studentId,
        String joinCode,
        String requestMessage
) {
}
