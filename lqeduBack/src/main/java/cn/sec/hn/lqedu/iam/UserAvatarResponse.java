package cn.sec.hn.lqedu.iam;

/**
 * 头像上传响应（BFF 对外返回 {@code { avatarUrl }}，内部用更新时间做缓存版号）。
 *
 * <p>{@code updatedAtEpochMillis} 是「本次写入的库时间」的毫秒值：BFF 把它拼进
 * 头像读取地址（{@code ?v=...}），保证「地址不变而字节变化」时 img 一定能重新拉取。
 */
public record UserAvatarResponse(
        String contentType,
        int byteSize,
        long updatedAtEpochMillis
) {
}