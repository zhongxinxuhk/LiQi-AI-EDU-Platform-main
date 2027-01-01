package cn.sec.hn.lqedu.gateway;

import org.junit.jupiter.api.Test;
import org.springframework.mock.web.MockFilterChain;
import org.springframework.mock.web.MockHttpServletRequest;
import org.springframework.mock.web.MockHttpServletResponse;

import javax.crypto.Mac;
import javax.crypto.spec.SecretKeySpec;
import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.time.Instant;
import java.util.Base64;
import java.util.Map;
import java.util.concurrent.atomic.AtomicLong;

import static org.assertj.core.api.Assertions.assertThat;

class GatewayRateLimiterAndEvictionTest {

    @Test
    void localWindowEnforcesRequestsPerMinute() {
        GatewayRateLimiter limiter = new GatewayRateLimiter(false, "127.0.0.1", 6379, "");
        assertThat(limiter.tryAcquire("clientA:/api/labs", 2)).isTrue();
        assertThat(limiter.tryAcquire("clientA:/api/labs", 2)).isTrue();
        assertThat(limiter.tryAcquire("clientA:/api/labs", 2)).isFalse();
        assertThat(limiter.tryAcquire("clientB:/api/labs", 2)).isTrue();
    }

    @Test
    void redisResp2IncrAndFailoverWork() throws Exception {
        AtomicLong counter = new AtomicLong(0);
        try (ServerSocket server = new ServerSocket(0)) {
            int port = server.getLocalPort();
            Thread stub = new Thread(() -> {
                for (int i = 0; i < 3; i++) {
                    try (Socket s = server.accept()) {
                        BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                        OutputStream out = s.getOutputStream();
                        // Read RESP2 array: *2 \r\n $4 \r\n INCR \r\n $<len> \r\n <key> \r\n
                        String header = in.readLine();
                        if (header != null && header.startsWith("*")) {
                            int argc = Integer.parseInt(header.substring(1));
                            for (int a = 0; a < argc; a++) {
                                in.readLine(); // $len
                                in.readLine(); // arg
                            }
                            long val = counter.incrementAndGet();
                            out.write((":" + val + "\r\n").getBytes(StandardCharsets.UTF_8));
                            out.flush();
                            if (val == 1L) {
                                // Read PEXPIRE
                                String h2 = in.readLine();
                                if (h2 != null && h2.startsWith("*")) {
                                    int argc2 = Integer.parseInt(h2.substring(1));
                                    for (int a = 0; a < argc2; a++) {
                                        in.readLine();
                                        in.readLine();
                                    }
                                    out.write(":1\r\n".getBytes(StandardCharsets.UTF_8));
                                    out.flush();
                                }
                            }
                        }
                    } catch (Exception ignored) {
                    }
                }
            });
            stub.setDaemon(true);
            stub.start();

            GatewayRateLimiter limiter = new GatewayRateLimiter(true, "127.0.0.1", port, "");
            assertThat(limiter.tryAcquire("redis-client:/api/iam", 2)).isTrue();
            assertThat(limiter.tryAcquire("redis-client:/api/iam", 2)).isTrue();
            assertThat(limiter.tryAcquire("redis-client:/api/iam", 2)).isFalse();
            assertThat(counter.get()).isEqualTo(3L);
        }

        // Unreachable Redis port gracefully degrades to local limiter
        GatewayRateLimiter degraded = new GatewayRateLimiter(true, "127.0.0.1", 1, "");
        assertThat(degraded.tryAcquire("degraded-client:/api/iam", 1)).isTrue();
        assertThat(degraded.tryAcquire("degraded-client:/api/iam", 1)).isFalse();
    }

    @Test
    void tokenVersionEvictEndpointClearsCacheAndReturnsOk() {
        GatewayTokenVersionGuard guard = new GatewayTokenVersionGuard(false, 5000L, "http://127.0.0.1:8081");
        GatewayRouteGovernanceController controller = new GatewayRouteGovernanceController(
                new org.springframework.cloud.gateway.server.mvc.config.GatewayMvcProperties(),
                guard
        );

        var resp = controller.evictTokenVersion("user-123");
        assertThat(resp.getStatusCode().value()).isEqualTo(200);
        assertThat(resp.getBody()).isNotNull();
        assertThat(resp.getBody().get("evicted")).isEqualTo(true);
        assertThat(resp.getBody().get("userId")).isEqualTo("user-123");
    }

    @Test
    void studentJwtCannotDirectlyCallSchedulerOrProvisionerApis() throws Exception {
        String secret = "test-gateway-secret-key-2027";
        GatewayGovernanceFilter filter = new GatewayGovernanceFilter(false, 600, true, secret);

        String studentJwt = signJwt(secret, "{\"sub\":\"stu-1\",\"role\":\"STUDENT\",\"exp\":" + (Instant.now().getEpochSecond() + 3600) + "}");
        MockHttpServletRequest stuReq = new MockHttpServletRequest("POST", "/api/scheduler/jobs");
        stuReq.addHeader("Authorization", "Bearer " + studentJwt);
        MockHttpServletResponse stuResp = new MockHttpServletResponse();
        filter.doFilter(stuReq, stuResp, new MockFilterChain());
        assertThat(stuResp.getStatus()).isEqualTo(403);
        assertThat(stuResp.getContentAsString()).contains("SYS-1003");

        String teacherJwt = signJwt(secret, "{\"sub\":\"tch-1\",\"role\":\"TEACHER\",\"exp\":" + (Instant.now().getEpochSecond() + 3600) + "}");
        MockHttpServletRequest tchReq = new MockHttpServletRequest("GET", "/api/provisioner/providers");
        tchReq.addHeader("Authorization", "Bearer " + teacherJwt);
        MockHttpServletResponse tchResp = new MockHttpServletResponse();
        filter.doFilter(tchReq, tchResp, new MockFilterChain());
        assertThat(tchResp.getStatus()).isEqualTo(200);
    }

    private static String signJwt(String secret, String payloadJson) throws Exception {
        String header = Base64.getUrlEncoder().withoutPadding().encodeToString("{\"alg\":\"HS256\",\"typ\":\"JWT\"}".getBytes(StandardCharsets.UTF_8));
        String payload = Base64.getUrlEncoder().withoutPadding().encodeToString(payloadJson.getBytes(StandardCharsets.UTF_8));
        Mac mac = Mac.getInstance("HmacSHA256");
        mac.init(new SecretKeySpec(secret.getBytes(StandardCharsets.UTF_8), "HmacSHA256"));
        String sig = Base64.getUrlEncoder().withoutPadding().encodeToString(mac.doFinal((header + "." + payload).getBytes(StandardCharsets.UTF_8)));
        return header + "." + payload + "." + sig;
    }
}
