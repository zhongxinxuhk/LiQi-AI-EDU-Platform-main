package cn.sec.hn.lqedu.infrastructure.middleware;

public record MiddlewareComponentHealth(
        String name,
        String status,
        long latencyMs,
        String detail,
        String error
) {

    public static MiddlewareComponentHealth up(String name, long latencyMs, String detail) {
        return new MiddlewareComponentHealth(name, "UP", latencyMs, detail, null);
    }

    public static MiddlewareComponentHealth down(String name, long latencyMs, Exception exception) {
        return new MiddlewareComponentHealth(name, "DOWN", latencyMs, null, exception.getMessage());
    }

    public boolean up() {
        return "UP".equals(status);
    }
}
