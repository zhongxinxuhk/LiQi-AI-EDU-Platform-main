package cn.sec.hn.lqedu.provider;

import java.util.UUID;

/**
 * 一次供给请求；attemptId 是幂等键，重放时必须复用同一实例。
 */
public record LaunchSpec(
        UUID attemptId,
        UUID sessionId,
        UUID userId,
        String labId,
        String image,
        String basePath
) {
}
