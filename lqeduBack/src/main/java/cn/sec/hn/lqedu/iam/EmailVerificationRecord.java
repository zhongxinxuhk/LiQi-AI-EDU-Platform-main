package cn.sec.hn.lqedu.iam;

import java.time.OffsetDateTime;
import java.util.UUID;

public record EmailVerificationRecord(
        UUID id,
        String email,
        String purpose,
        String codeHash,
        String codeSalt,
        int attempts,
        OffsetDateTime sentAt,
        OffsetDateTime expiresAt,
        OffsetDateTime consumedAt
) {
}
