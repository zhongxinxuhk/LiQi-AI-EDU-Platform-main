package cn.sec.hn.lqedu.iam;

import org.springframework.http.HttpStatus;

public class ApiException extends RuntimeException {
    private final HttpStatus status;
    private final String code;

    public ApiException(HttpStatus status, String message) {
        this(status, null, message);
    }

    /**
     * @param code 机器可读错误码（可空）。供前端 BFF 做分支判定 ——
     *             例如两步验证「缺验证码 / 验证码错误 / 已锁定」需要区分处理，
     *             判据必须是机器码而不是提示文案（文案会变，语义不能靠嗅探）。
     */
    public ApiException(HttpStatus status, String code, String message) {
        super(message);
        this.status = status;
        this.code = code;
    }

    public HttpStatus status() {
        return status;
    }

    public String code() {
        return code;
    }
}
