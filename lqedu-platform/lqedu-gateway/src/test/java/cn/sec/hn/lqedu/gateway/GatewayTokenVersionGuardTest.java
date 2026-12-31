package cn.sec.hn.lqedu.gateway;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.DisplayName;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.nio.charset.StandardCharsets;
import java.util.UUID;

import static org.junit.jupiter.api.Assertions.assertFalse;
import static org.junit.jupiter.api.Assertions.assertTrue;

class GatewayTokenVersionGuardTest {

    @Test
    @DisplayName("令牌版本守卫：拦截旧版本 tv 与已冻结账号，放行最新 ACTIVE 版本")
    void validatesTokenVersionAndFrozenStatusAgainstIam() throws Exception {
        UUID activeUser = UUID.randomUUID();
        UUID frozenUser = UUID.randomUUID();

        HttpServer iamStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        iamStub.createContext("/internal/iam/users/", exchange -> {
            String path = exchange.getRequestURI().getPath();
            String body = path.contains(frozenUser.toString())
                    ? "{\"status\":\"FROZEN\",\"tokenVersion\":4,\"role\":\"STUDENT\"}"
                    : "{\"status\":\"ACTIVE\",\"tokenVersion\":3,\"role\":\"ORG_ADMIN\"}";
            byte[] bytes = body.getBytes(StandardCharsets.UTF_8);
            exchange.getResponseHeaders().add("Content-Type", "application/json");
            exchange.sendResponseHeaders(200, bytes.length);
            exchange.getResponseBody().write(bytes);
            exchange.close();
        });
        iamStub.start();

        try {
            String baseUrl = "http://127.0.0.1:" + iamStub.getAddress().getPort();
            GatewayTokenVersionGuard guard = new GatewayTokenVersionGuard(true, 5000L, baseUrl);

            // 旧版 JWT (tv=2 < 3) 应被立即拦截
            GatewayTokenVersionGuard.ValidationResult stale = guard.verify(activeUser.toString(), 2);
            assertFalse(stale.valid());

            // 最新版本 JWT (tv=3 == 3) 放行
            GatewayTokenVersionGuard.ValidationResult fresh = guard.verify(activeUser.toString(), 3);
            assertTrue(fresh.valid());

            // 冻结账号即使 tv 匹配也立即拦截
            GatewayTokenVersionGuard.ValidationResult frozen = guard.verify(frozenUser.toString(), 4);
            assertFalse(frozen.valid());
        } finally {
            iamStub.stop(0);
        }
    }
}
