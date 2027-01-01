package cn.sec.hn.lqedu.gateway;

import cn.sec.hn.lqedu.common.cache.CacheKeyStandard;
import cn.sec.hn.lqedu.common.cache.LqeduRedisClient;
import cn.sec.hn.lqedu.common.mq.LqeduRabbitPublisher;
import cn.sec.hn.lqedu.common.mq.MqTopologyStandard;
import cn.sec.hn.lqedu.common.tracing.TraceContext;
import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicReference;

import static org.assertj.core.api.Assertions.assertThat;

class MiddlewareStandardClientTest {

    @Test
    void cacheKeyStandardEnforcesUnifiedPrefixAndStructure() {
        assertThat(CacheKeyStandard.iamTokenVersion("u-1")).isEqualTo("lqedu:iam:tv:u-1");
        assertThat(CacheKeyStandard.gatewayRateLimit("10.0.0.1:/api/labs", 100L))
                .isEqualTo("lqedu:gw:rl:10.0.0.1:/api/labs:100");
        assertThat(CacheKeyStandard.labLeaderboard("tpl-9")).isEqualTo("lqedu:lab:lb:tpl-9");
        assertThat(CacheKeyStandard.academicEnrollment("s1", "AI-101")).isEqualTo("lqedu:aca:enroll:s1:AI-101");
    }

    @Test
    void redisClientSupportsPingSetExGetDelAndGracefulFallback() throws Exception {
        Map<String, String> store = new ConcurrentHashMap<>();
        try (ServerSocket server = new ServerSocket(0)) {
            int port = server.getLocalPort();
            Thread stub = new Thread(() -> {
                for (int i = 0; i < 4; i++) {
                    try (Socket s = server.accept()) {
                        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                        OutputStream out = s.getOutputStream();
                        String header = in.readLine();
                        if (header != null && header.startsWith("*")) {
                            int argc = Integer.parseInt(header.substring(1));
                            String[] args = new String[argc];
                            for (int a = 0; a < argc; a++) {
                                in.readLine();
                                args[a] = in.readLine();
                            }
                            String cmd = args[0].toUpperCase();
                            switch (cmd) {
                                case "PING" -> out.write("+PONG\r\n".getBytes(StandardCharsets.UTF_8));
                                case "SETEX" -> {
                                    store.put(args[1], args[3]);
                                    out.write("+OK\r\n".getBytes(StandardCharsets.UTF_8));
                                }
                                case "GET" -> {
                                    String val = store.get(args[1]);
                                    if (val == null) {
                                        out.write("$-1\r\n".getBytes(StandardCharsets.UTF_8));
                                    } else {
                                        byte[] b = val.getBytes(StandardCharsets.UTF_8);
                                        out.write(("$" + b.length + "\r\n" + val + "\r\n").getBytes(StandardCharsets.UTF_8));
                                    }
                                }
                                case "DEL" -> {
                                    int removed = store.remove(args[1]) != null ? 1 : 0;
                                    out.write((":" + removed + "\r\n").getBytes(StandardCharsets.UTF_8));
                                }
                                default -> out.write("-ERR unknown\r\n".getBytes(StandardCharsets.UTF_8));
                            }
                            out.flush();
                        }
                    } catch (Exception ignored) {
                    }
                }
            });
            stub.setDaemon(true);
            stub.start();

            LqeduRedisClient client = new LqeduRedisClient(true, "127.0.0.1", port, "", 300);
            assertThat(client.ping()).isTrue();
            String key = CacheKeyStandard.iamTokenVersion("user-42");
            assertThat(client.setEx(key, 30, "{\"tokenVersion\":2}")).isTrue();
            assertThat(client.get(key)).contains("{\"tokenVersion\":2}");
            assertThat(client.delete(key)).isTrue();
        }

        // Unreachable Redis degrades gracefully without throwing
        LqeduRedisClient offline = new LqeduRedisClient(true, "127.0.0.1", 1, "", 100);
        assertThat(offline.get("lqedu:iam:tv:any")).isEmpty();
        assertThat(offline.ping()).isFalse();
    }

    @Test
    void rabbitPublisherWrapsStandardEnvelopeWithTraceparent() throws Exception {
        AtomicReference<String> receivedPath = new AtomicReference<>();
        AtomicReference<String> receivedBody = new AtomicReference<>();
        HttpServer server = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
        server.createContext("/api/exchanges/", ex -> {
            receivedPath.set(ex.getRequestURI().getRawPath());
            receivedBody.set(new String(ex.getRequestBody().readAllBytes(), StandardCharsets.UTF_8));
            byte[] resp = "{\"routed\":true}".getBytes(StandardCharsets.UTF_8);
            ex.sendResponseHeaders(200, resp.length);
            ex.getResponseBody().write(resp);
            ex.close();
        });
        server.start();
        try (TraceContext.Scope ignored = TraceContext.openScope(
                TraceContext.fromIncoming("00-4bf92f3577b34da6a3ce929d0e0e4736-00f067aa0ba902b7-01", "req-1"))) {
            String baseUrl = "http://127.0.0.1:" + server.getAddress().getPort();
            LqeduRabbitPublisher pub = new LqeduRabbitPublisher(
                    true, baseUrl, MqTopologyStandard.EXCHANGE_EVENTS, "lqedu", "secret", "lqedu-iam");
            boolean ok = pub.publish(MqTopologyStandard.RK_IAM_USER_EVICTED, "org-1", Map.of("userId", "u-9"));
            assertThat(ok).isTrue();
            assertThat(receivedPath.get()).isEqualTo("/api/exchanges/%2F/lqedu.events.topic/publish");
            assertThat(receivedBody.get()).contains("iam.user.evicted");
            assertThat(receivedBody.get()).contains("4bf92f3577b34da6a3ce929d0e0e4736");
            assertThat(receivedBody.get()).contains("lqedu-iam");
        } finally {
            server.stop(0);
        }
    }
}
