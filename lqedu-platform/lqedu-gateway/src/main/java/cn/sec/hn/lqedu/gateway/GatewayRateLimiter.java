package cn.sec.hn.lqedu.gateway;

import cn.sec.hn.lqedu.common.cache.CacheKeyStandard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.stereotype.Component;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.concurrent.atomic.AtomicInteger;

/**
 * 生产级网关限流器：
 * 支持多实例 Redis 固定窗口计数（轻量原生 RESP2 INCR + PEXPIRE，无重型依赖），
 * 在未启用 Redis 或 Redis 瞬时不可达时自动优雅降级为本地内存滑动窗口计数。
 */
@Component
public class GatewayRateLimiter {

    private final boolean redisEnabled;
    private final String redisHost;
    private final int redisPort;
    private final String redisPassword;
    private final Map<String, LocalWindow> localWindows = new ConcurrentHashMap<>();

    public GatewayRateLimiter(
            @Value("${lqedu.gateway.rate-limit.redis-enabled:false}") boolean redisEnabled,
            @Value("${lqedu.gateway.rate-limit.redis-host:127.0.0.1}") String redisHost,
            @Value("${lqedu.gateway.rate-limit.redis-port:6379}") int redisPort,
            @Value("${lqedu.gateway.rate-limit.redis-password:}") String redisPassword
    ) {
        this.redisEnabled = redisEnabled;
        this.redisHost = redisHost;
        this.redisPort = redisPort;
        this.redisPassword = redisPassword == null ? "" : redisPassword;
    }

    public boolean tryAcquire(String key, int requestsPerMinute) {
        int limit = Math.max(1, requestsPerMinute);
        if (redisEnabled) {
            Long count = tryRedisIncr(CacheKeyStandard.gatewayRateLimit(key, System.currentTimeMillis() / 60_000L));
            if (count != null) {
                return count <= limit;
            }
        }
        return tryLocalAcquire(key, limit);
    }

    private boolean tryLocalAcquire(String key, int limit) {
        long minute = System.currentTimeMillis() / 60_000L;
        LocalWindow counter = localWindows.compute(key, (k, existing) -> {
            if (existing == null || existing.minute != minute) {
                return new LocalWindow(minute);
            }
            return existing;
        });
        return counter.count.incrementAndGet() <= limit;
    }

    private Long tryRedisIncr(String redisKey) {
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(redisHost, redisPort), 250);
            socket.setSoTimeout(250);
            OutputStream out = socket.getOutputStream();
            BufferedReader in = new BufferedReader(new InputStreamReader(socket.getInputStream(), StandardCharsets.UTF_8));

            if (!redisPassword.isEmpty()) {
                writeResp(out, "AUTH", redisPassword);
                String authResp = in.readLine();
                if (authResp == null || !authResp.startsWith("+")) {
                    return null;
                }
            }
            writeResp(out, "INCR", redisKey);
            String incrResp = in.readLine();
            if (incrResp == null || !incrResp.startsWith(":")) {
                return null;
            }
            long count = Long.parseLong(incrResp.substring(1).trim());
            if (count == 1L) {
                writeResp(out, "PEXPIRE", redisKey, "65000");
                in.readLine();
            }
            return count;
        } catch (Exception ignored) {
            return null;
        }
    }

    private static void writeResp(OutputStream out, String... args) throws Exception {
        StringBuilder sb = new StringBuilder("*").append(args.length).append("\r\n");
        for (String arg : args) {
            byte[] bytes = arg.getBytes(StandardCharsets.UTF_8);
            sb.append("$").append(bytes.length).append("\r\n").append(arg).append("\r\n");
        }
        out.write(sb.toString().getBytes(StandardCharsets.UTF_8));
        out.flush();
    }

    private static final class LocalWindow {
        final long minute;
        final AtomicInteger count = new AtomicInteger(0);

        LocalWindow(long minute) {
            this.minute = minute;
        }
    }
}
