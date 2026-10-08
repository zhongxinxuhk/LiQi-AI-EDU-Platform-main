package cn.sec.hn.lqedu.iam;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.http.HttpStatus;
import org.springframework.http.ResponseEntity;
import org.springframework.http.converter.HttpMessageNotReadableException;
import org.springframework.web.bind.annotation.ExceptionHandler;
import org.springframework.web.bind.annotation.RestControllerAdvice;
import org.springframework.web.method.annotation.MethodArgumentTypeMismatchException;
import org.springframework.web.multipart.MaxUploadSizeExceededException;
import org.springframework.web.multipart.MultipartException;

@RestControllerAdvice
public class ApiExceptionHandler {
    private static final Logger log = LoggerFactory.getLogger(ApiExceptionHandler.class);

    @ExceptionHandler(ApiException.class)
    public ResponseEntity<ApiErrorResponse> handleApiException(ApiException exception) {
        return ResponseEntity.status(exception.status())
                .body(new ApiErrorResponse(exception.getMessage(), exception.code()));
    }

    /**
     * 路径变量 / 查询参数类型不匹配（如 UUID 参数传入非 UUID 文本）。
     *
     * <p>必须显式声明：否则会被下方的 {@code Exception} 兜底处理器接走，
     * 把「客户端参数错误」报成 500，既误导调用方、也会以 ERROR 级别污染日志与错误预算。
     */
    @ExceptionHandler(MethodArgumentTypeMismatchException.class)
    public ResponseEntity<ApiErrorResponse> handleTypeMismatch(MethodArgumentTypeMismatchException exception) {
        log.warn("Rejected request with invalid parameter [{}]", exception.getName());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("请求参数 " + exception.getName() + " 不合法。"));
    }

    /** 请求体无法解析（JSON 语法错误 / 类型不匹配）：属客户端问题，返回 400 而非 500。 */
    @ExceptionHandler(HttpMessageNotReadableException.class)
    public ResponseEntity<ApiErrorResponse> handleUnreadableBody(HttpMessageNotReadableException exception) {
        log.warn("Rejected request with unreadable body: {}", exception.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("请求体格式不合法。"));
    }

    /**
     * multipart 超限（头像上传，P2）：BFF 已先收敛到 2MB，这里是直连后端的兜底。
     *
     * <p>必须映射为 400：这是调用方输入问题，落到下面的 Exception 兜底会报成 500，
     * 既误导调用方，也会把可预期的输入错误写成 ERROR 级日志与错误预算。
     */
    @ExceptionHandler(MaxUploadSizeExceededException.class)
    public ResponseEntity<ApiErrorResponse> handleUploadTooLarge(MaxUploadSizeExceededException exception) {
        log.warn("Rejected oversized multipart upload: {}", exception.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("头像文件不能超过 2MB。"));
    }

    /** 其余 multipart 解析失败（缺 boundary / 报文损坏）：同为客户端输入问题。 */
    @ExceptionHandler(MultipartException.class)
    public ResponseEntity<ApiErrorResponse> handleMultipartFailure(MultipartException exception) {
        log.warn("Rejected malformed multipart request: {}", exception.getMessage());
        return ResponseEntity.status(HttpStatus.BAD_REQUEST)
                .body(new ApiErrorResponse("上传内容不合法，请重新选择头像文件。"));
    }

    @ExceptionHandler(Exception.class)
    public ResponseEntity<ApiErrorResponse> handleException(Exception exception) {
        log.error("Unhandled API exception", exception);
        return ResponseEntity.status(HttpStatus.INTERNAL_SERVER_ERROR)
                .body(new ApiErrorResponse("服务异常，请稍后重试。"));
    }
}
