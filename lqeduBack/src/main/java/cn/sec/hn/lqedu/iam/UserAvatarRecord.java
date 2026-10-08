package cn.sec.hn.lqedu.iam;

import java.time.OffsetDateTime;

/**
 * 用户头像行快照（{@code sys_user_avatar}，V27）。
 *
 * <p>{@code content} 是原始字节；{@code contentType} 为服务端嗅探结果，
 * 读取接口（BFF 代理）据此回写 Content-Type。
 */
public record UserAvatarRecord(
        String contentType,
        int byteSize,
        byte[] content,
        OffsetDateTime updatedAt
) {
}