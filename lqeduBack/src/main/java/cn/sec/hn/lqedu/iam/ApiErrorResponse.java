package cn.sec.hn.lqedu.iam;

/**
 * 统一错误响应体。
 *
 * @param message 面向使用者的中文提示（4xx 原样透传客户端）
 * @param code    机器可读错误码，可空；无特殊分支的错误不携带
 */
public record ApiErrorResponse(String message, String code) {

    public ApiErrorResponse(String message) {
        this(message, null);
    }
}
