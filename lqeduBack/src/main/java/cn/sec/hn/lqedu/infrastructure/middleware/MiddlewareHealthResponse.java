package cn.sec.hn.lqedu.infrastructure.middleware;

import java.time.Instant;
import java.util.List;

public record MiddlewareHealthResponse(
        String status,
        Instant checkedAt,
        List<MiddlewareComponentHealth> components
) {

    public static MiddlewareHealthResponse of(List<MiddlewareComponentHealth> components) {
        boolean allUp = components.stream().allMatch(MiddlewareComponentHealth::up);
        return new MiddlewareHealthResponse(allUp ? "UP" : "DOWN", Instant.now(), components);
    }

    public boolean allUp() {
        return "UP".equals(status);
    }
}
