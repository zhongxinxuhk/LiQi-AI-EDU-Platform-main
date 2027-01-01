package cn.sec.hn.lqedu.iam;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.net.InetSocketAddress;
import java.util.UUID;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayEvictionClientTest {

    @Test
    void postsEvictionToGatewayAndFailsOpenWhenUnreachable() throws Exception {
        UUID userId = UUID.randomUUID();
        AtomicReference<String> hitPath = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/gateway/token-version/evict/", exchange -> {
            hitPath.set(exchange.getRequestMethod() + " " + exchange.getRequestURI().getPath());
            exchange.sendResponseHeaders(200, 0);
            exchange.close();
        });
        server.start();
        try {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            GatewayEvictionClient client = new GatewayEvictionClient(true, baseUrl);
            assertThat(client.evictUser(userId)).isTrue();
            assertThat(hitPath.get()).isEqualTo("POST /api/gateway/token-version/evict/" + userId);
        } finally {
            server.stop(0);
        }

        // Disabled mode returns false without network call
        GatewayEvictionClient disabled = new GatewayEvictionClient(false, "http://127.0.0.1:1");
        assertThat(disabled.evictUser(userId)).isFalse();

        // Unreachable gateway fails open cleanly
        GatewayEvictionClient unreachable = new GatewayEvictionClient(true, "http://127.0.0.1:1");
        assertThat(unreachable.evictUser(userId)).isFalse();
    }
}
