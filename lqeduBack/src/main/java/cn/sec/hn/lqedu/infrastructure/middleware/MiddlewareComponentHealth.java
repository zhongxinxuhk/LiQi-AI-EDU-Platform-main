package cn.sec.hn.lqedu.infrastructure.middleware;

/**
 * 中间件健康快照。
 *
 * <p>对外响应严格脱敏：不返回数据库名、主机、连接串、账号或异常明细；
 * 失败原因统一为 {@link #UNAVAILABLE}，具体堆栈与错误信息只写入服务端日志。
 */
public record MiddlewareComponentHealth(
        String name,
        String status,
        long latencyMs,
        String error
) {

    public static final String STATUS_UP = "UP";
    public static final String STATUS_DOWN = "DOWN";
    public static final String UNAVAILABLE = "UNAVAILABLE";

    public static MiddlewareComponentHealth up(String name, long latencyMs) {
        return new MiddlewareComponentHealth(name, STATUS_UP, latencyMs, null);
    }

    public static MiddlewareComponentHealth down(String name, long latencyMs) {
        return new MiddlewareComponentHealth(name, STATUS_DOWN, latencyMs, UNAVAILABLE);
    }

    public boolean up() {
        return STATUS_UP.equals(status);
    }
}
