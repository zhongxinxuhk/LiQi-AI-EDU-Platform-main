package cn.sec.hn.lqedu.iam;

import java.util.UUID;

public record SmtpMailTestRequest(
        UUID serverId,
        String testEmail
) {
}
