package cn.sec.hn.lqedu.academic;

import java.util.UUID;

public record ClassMembershipResponse(
        UUID classId,
        UUID studentId,
        String status,
        String source
) {
}
