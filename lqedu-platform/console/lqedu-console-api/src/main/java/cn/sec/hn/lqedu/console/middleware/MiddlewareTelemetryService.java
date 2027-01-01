package cn.sec.hn.lqedu.console.middleware;

import cn.sec.hn.lqedu.console.docker.DockerServiceDiscoveryService;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import com.fasterxml.jackson.core.type.TypeReference;
import com.fasterxml.jackson.databind.ObjectMapper;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Service;

import java.io.BufferedInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.Socket;
import java.net.URI;
import java.net.http.HttpClient;
import java.net.http.HttpRequest;
import java.net.http.HttpResponse;
import java.nio.charset.StandardCharsets;
import java.time.Duration;
import java.time.Instant;
import java.time.ZoneId;
import java.time.format.DateTimeFormatter;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Base64;
import java.util.Deque;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

/**
 * 基座中间件（Redis 缓存 + RabbitMQ 消息队列）实时性能指标采集引擎：
 * - Redis：原生 RESP2 PING + INFO 采集延迟、QPS、命中率、内存占用、连接数、淘汰键、总 Key 数与 AOF 状态；
 * - RabbitMQ：通过 Management HTTP API 采集集群吞吐速率、消息积压、Unacked、连接/消费者及全部队列明细（含 DLQ 死信告警）；
 * - 内置最近 30 个采样点滚动时序缓冲，直接驱动基座前端实时性能趋势图。
 */
@Service
public class MiddlewareTelemetryService {

    private static final Logger log = LoggerFactory.getLogger(MiddlewareTelemetryService.class);
    private static final int MAX_HISTORY_POINTS = 30;
    private static final DateTimeFormatter HH_MM_SS =
            DateTimeFormatter.ofPattern("HH:mm:ss").withZone(ZoneId.systemDefault());

    private final JdbcTemplate jdbc;
    private final SecretCodec secrets;
    private final DockerServiceDiscoveryService dockerDiscovery;
    private final ObjectMapper mapper = new ObjectMapper();
    private final HttpClient httpClient = HttpClient.newBuilder()
            .connectTimeout(Duration.ofSeconds(2))
            .build();
    private final Deque<Map<String, Object>> history = new ArrayDeque<>();

    private final String defaultRedisHost;
    private final int defaultRedisPort;
    private final String defaultRedisPassword;
    private final String defaultMqHttpUrl;
    private final String defaultMqUser;
    private final String defaultMqPass;

    public MiddlewareTelemetryService(
            String defaultRedisHost,
            int defaultRedisPort,
            String defaultRedisPassword,
            String defaultMqHttpUrl,
            String defaultMqUser,
            String defaultMqPass
    ) {
        this(null, null, null, defaultRedisHost, defaultRedisPort, defaultRedisPassword,
                defaultMqHttpUrl, defaultMqUser, defaultMqPass);
    }

    @Autowired
    public MiddlewareTelemetryService(
            JdbcTemplate jdbc,
            SecretCodec secrets,
            @Autowired(required = false) DockerServiceDiscoveryService dockerDiscovery,
            @Value("${lqedu.redis.host:${LQEDU_REDIS_HOST:127.0.0.1}}") String defaultRedisHost,
            @Value("${lqedu.redis.port:${LQEDU_REDIS_PORT:6379}}") int defaultRedisPort,
            @Value("${lqedu.redis.password:${LQEDU_REDIS_PASSWORD:}}") String defaultRedisPassword,
            @Value("${lqedu.mq.http-url:${LQEDU_MQ_HTTP_URL:http://127.0.0.1:15672}}") String defaultMqHttpUrl,
            @Value("${lqedu.mq.username:${LQEDU_MQ_USER:lqedu}}") String defaultMqUser,
            @Value("${lqedu.mq.password:${LQEDU_MQ_PASS:}}") String defaultMqPass
    ) {
        this.jdbc = jdbc;
        this.secrets = secrets;
        this.dockerDiscovery = dockerDiscovery;
        this.defaultRedisHost = blankTo(defaultRedisHost, "127.0.0.1");
        this.defaultRedisPort = defaultRedisPort <= 0 ? 6379 : defaultRedisPort;
        this.defaultRedisPassword = defaultRedisPassword == null ? "" : defaultRedisPassword;
        this.defaultMqHttpUrl = blankTo(defaultMqHttpUrl, "http://127.0.0.1:15672").replaceAll("/+$", "");
        this.defaultMqUser = blankTo(defaultMqUser, "lqedu");
        this.defaultMqPass = defaultMqPass == null ? "" : defaultMqPass;
    }

    @Scheduled(fixedDelayString = "${lqedu.middleware.metrics-sample-ms:15000}",
            initialDelayString = "${lqedu.middleware.metrics-initial-delay-ms:10000}")
    public void scheduledSample() {
        try {
            collectAndRecord();
        } catch (Exception ex) {
            log.debug("中间件定时指标采样跳过: {}", ex.getMessage());
        }
    }

    public Map<String, Object> collectAndRecord() {
        Map<String, Object> redis = collectRedisMetrics();
        Map<String, Object> rabbitmq = collectRabbitMqMetrics();
        Instant now = Instant.now();

        Map<String, Object> point = new LinkedHashMap<>();
        point.put("time", HH_MM_SS.format(now));
        point.put("ts", now.toString());
        point.put("redisOnline", Boolean.TRUE.equals(redis.get("online")));
        point.put("redisOpsPerSec", asLong(redis.get("opsPerSec")));
        point.put("redisHitRate", asDouble(redis.get("hitRate")));
        point.put("redisMemoryMb", round2(asLong(redis.get("usedMemoryBytes")) / (1024.0 * 1024.0)));
        point.put("redisLatencyMs", asLong(redis.get("latencyMs")));
        point.put("mqOnline", Boolean.TRUE.equals(rabbitmq.get("online")));
        point.put("mqPublishRate", asDouble(rabbitmq.get("publishRate")));
        point.put("mqDeliverRate", asDouble(rabbitmq.get("deliverRate")));
        point.put("mqReadyMessages", asLong(rabbitmq.get("messagesReady")));
        point.put("mqDlqMessages", asLong(rabbitmq.get("dlqMessages")));

        List<Map<String, Object>> historySnapshot;
        synchronized (history) {
            history.addLast(point);
            while (history.size() > MAX_HISTORY_POINTS) {
                history.removeFirst();
            }
            historySnapshot = new ArrayList<>(history);
        }

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("collectedAt", now.toString());
        out.put("redis", redis);
        out.put("rabbitmq", rabbitmq);
        out.put("history", historySnapshot);
        return out;
    }

    public Map<String, Object> collectRedisMetrics() {
        RedisTarget target = resolveRedisTarget();
        Map<String, Object> primary = probeRedisTarget(target);
        if (Boolean.TRUE.equals(primary.get("online"))) {
            return primary;
        }
        // 在 macOS Docker Desktop 等宿主机无法直连容器桥接 IP 的环境，自动回退到本地回环地址
        if (!target.host().equals(defaultRedisHost) || target.port() != defaultRedisPort) {
            RedisTarget fallback = new RedisTarget(
                    target.name() + " (回环兜底)", defaultRedisHost, defaultRedisPort, target.password());
            Map<String, Object> second = probeRedisTarget(fallback);
            if (Boolean.TRUE.equals(second.get("online"))) {
                return second;
            }
        }
        return primary;
    }

    private Map<String, Object> probeRedisTarget(RedisTarget target) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", target.name());
        out.put("endpoint", target.host() + ":" + target.port());

        long started = System.currentTimeMillis();
        try (Socket socket = new Socket()) {
            socket.connect(new InetSocketAddress(target.host(), target.port()), 1200);
            socket.setSoTimeout(1500);
            OutputStream outStream = socket.getOutputStream();
            BufferedInputStream in = new BufferedInputStream(socket.getInputStream());

            if (!target.password().isEmpty()) {
                writeResp(outStream, "AUTH", target.password());
                String authResp = readLine(in);
                if (authResp == null || !authResp.startsWith("+")) {
                    throw new IOException("Redis 认证失败：" + authResp);
                }
            }
            writeResp(outStream, "PING");
            String pong = readLine(in);
            long latencyMs = Math.max(1L, System.currentTimeMillis() - started);
            if (pong == null || !pong.startsWith("+PONG")) {
                throw new IOException("Redis PING 响应异常：" + pong);
            }

            writeResp(outStream, "INFO");
            String bulkHeader = readLine(in);
            if (bulkHeader == null || !bulkHeader.startsWith("$")) {
                throw new IOException("Redis INFO 响应异常");
            }
            int len = Integer.parseInt(bulkHeader.substring(1).trim());
            String rawInfo = len > 0 ? new String(readExact(in, len), StandardCharsets.UTF_8) : "";

            Map<String, Object> parsed = parseRedisInfo(rawInfo);
            out.put("online", true);
            out.put("latencyMs", latencyMs);
            out.putAll(parsed);
            return out;
        } catch (Exception ex) {
            out.put("online", false);
            out.put("latencyMs", 0L);
            out.put("error", ex.getMessage());
            out.put("opsPerSec", 0L);
            out.put("hitRate", 0.0);
            out.put("usedMemoryBytes", 0L);
            out.put("maxMemoryBytes", 0L);
            out.put("memoryUsagePercent", 0.0);
            out.put("connectedClients", 0L);
            out.put("totalKeys", 0L);
            out.put("evictedKeys", 0L);
            return out;
        }
    }

    public static Map<String, Object> parseRedisInfo(String rawInfo) {
        Map<String, String> kv = new LinkedHashMap<>();
        long totalKeys = 0L;
        if (rawInfo != null) {
            for (String line : rawInfo.split("\r?\n")) {
                if (line.isEmpty() || line.startsWith("#")) continue;
                int idx = line.indexOf(':');
                if (idx <= 0) continue;
                String k = line.substring(0, idx).trim();
                String v = line.substring(idx + 1).trim();
                kv.put(k, v);
                if (k.matches("db\\d+")) {
                    for (String part : v.split(",")) {
                        if (part.startsWith("keys=")) {
                            totalKeys += parseLongSafe(part.substring(5));
                        }
                    }
                }
            }
        }
        long hits = parseLongSafe(kv.get("keyspace_hits"));
        long misses = parseLongSafe(kv.get("keyspace_misses"));
        double hitRate = (hits + misses) > 0 ? round2((hits * 100.0) / (hits + misses)) : 100.0;
        long usedMem = parseLongSafe(kv.get("used_memory"));
        long maxMem = parseLongSafe(kv.get("maxmemory"));
        double memPct = maxMem > 0 ? round2((usedMem * 100.0) / maxMem) : 0.0;

        Map<String, Object> res = new LinkedHashMap<>();
        res.put("version", kv.getOrDefault("redis_version", "unknown"));
        res.put("uptimeSeconds", parseLongSafe(kv.get("uptime_in_seconds")));
        res.put("connectedClients", parseLongSafe(kv.get("connected_clients")));
        res.put("blockedClients", parseLongSafe(kv.get("blocked_clients")));
        res.put("opsPerSec", parseLongSafe(kv.get("instantaneous_ops_per_sec")));
        res.put("usedMemoryBytes", usedMem);
        res.put("usedMemoryHuman", kv.getOrDefault("used_memory_human", "0B"));
        res.put("maxMemoryBytes", maxMem);
        res.put("maxMemoryHuman", kv.getOrDefault("maxmemory_human", maxMem == 0 ? "无上限" : (maxMem / (1024 * 1024)) + "M"));
        res.put("memoryUsagePercent", memPct);
        res.put("memFragmentationRatio", parseDoubleSafe(kv.get("mem_fragmentation_ratio")));
        res.put("keyspaceHits", hits);
        res.put("keyspaceMisses", misses);
        res.put("hitRate", hitRate);
        res.put("evictedKeys", parseLongSafe(kv.get("evicted_keys")));
        res.put("expiredKeys", parseLongSafe(kv.get("expired_keys")));
        res.put("totalKeys", totalKeys);
        res.put("aofEnabled", "1".equals(kv.get("aof_enabled")));
        return res;
    }

    public Map<String, Object> collectRabbitMqMetrics() {
        RabbitTarget target = resolveRabbitTarget();
        Map<String, Object> primary = probeRabbitTarget(target);
        if (Boolean.TRUE.equals(primary.get("online"))) {
            return primary;
        }
        if (!target.httpUrl().equals(defaultMqHttpUrl)) {
            RabbitTarget fallback = new RabbitTarget(
                    target.name() + " (回环兜底)", defaultMqHttpUrl, target.username(), target.password());
            Map<String, Object> second = probeRabbitTarget(fallback);
            if (Boolean.TRUE.equals(second.get("online"))) {
                return second;
            }
        }
        return primary;
    }

    @SuppressWarnings("unchecked")
    private Map<String, Object> probeRabbitTarget(RabbitTarget target) {
        Map<String, Object> out = new LinkedHashMap<>();
        out.put("name", target.name());
        out.put("endpoint", target.httpUrl());

        long started = System.currentTimeMillis();
        try {
            String basic = "Basic " + Base64.getEncoder()
                    .encodeToString((target.username() + ":" + target.password()).getBytes(StandardCharsets.UTF_8));
            Map<String, Object> overview = getJsonMap(target.httpUrl() + "/api/overview", basic);
            List<Map<String, Object>> queuesRaw = getJsonList(target.httpUrl() + "/api/queues", basic);
            long latencyMs = Math.max(1L, System.currentTimeMillis() - started);

            Map<String, Object> objectTotals = asMap(overview.get("object_totals"));
            Map<String, Object> queueTotals = asMap(overview.get("queue_totals"));
            Map<String, Object> msgStats = asMap(overview.get("message_stats"));

            double publishRate = round2(asDouble(asMap(msgStats.get("publish_details")).get("rate")));
            double deliverRate = round2(asDouble(asMap(msgStats.get("deliver_get_details")).get("rate")));
            if (deliverRate == 0.0) {
                deliverRate = round2(asDouble(asMap(msgStats.get("deliver_details")).get("rate")));
            }

            List<Map<String, Object>> queueRows = new ArrayList<>();
            long dlqMessages = 0L;
            for (Map<String, Object> q : queuesRaw) {
                String qName = String.valueOf(q.getOrDefault("name", ""));
                long messages = asLong(q.get("messages"));
                long ready = asLong(q.get("messages_ready"));
                long unacked = asLong(q.get("messages_unacknowledged"));
                long consumers = asLong(q.get("consumers"));
                long memBytes = asLong(q.get("memory"));
                Map<String, Object> qStats = asMap(q.get("message_stats"));
                double qPubRate = round2(asDouble(asMap(qStats.get("publish_details")).get("rate")));
                double qDelRate = round2(asDouble(asMap(qStats.get("deliver_get_details")).get("rate")));
                boolean isDlq = qName.toLowerCase().contains("dlq");
                if (isDlq) {
                    dlqMessages += messages;
                }
                Map<String, Object> row = new LinkedHashMap<>();
                row.put("name", qName);
                row.put("vhost", String.valueOf(q.getOrDefault("vhost", "/")));
                row.put("state", String.valueOf(q.getOrDefault("state", "running")));
                row.put("messages", messages);
                row.put("messagesReady", ready);
                row.put("messagesUnacked", unacked);
                row.put("consumers", consumers);
                row.put("publishRate", qPubRate);
                row.put("deliverRate", qDelRate);
                row.put("memoryBytes", memBytes);
                row.put("dlq", isDlq);
                queueRows.add(row);
            }

            out.put("online", true);
            out.put("latencyMs", latencyMs);
            out.put("version", String.valueOf(overview.getOrDefault("rabbitmq_version", "unknown")));
            out.put("erlangVersion", String.valueOf(overview.getOrDefault("erlang_version", "")));
            out.put("connections", asLong(objectTotals.get("connections")));
            out.put("channels", asLong(objectTotals.get("channels")));
            out.put("consumers", asLong(objectTotals.get("consumers")));
            out.put("exchanges", asLong(objectTotals.get("exchanges")));
            out.put("queueCount", asLong(objectTotals.get("queues")));
            out.put("totalMessages", asLong(queueTotals.get("messages")));
            out.put("messagesReady", asLong(queueTotals.get("messages_ready")));
            out.put("messagesUnacked", asLong(queueTotals.get("messages_unacknowledged")));
            out.put("publishRate", publishRate);
            out.put("deliverRate", deliverRate);
            out.put("dlqMessages", dlqMessages);
            out.put("queues", queueRows);
            return out;
        } catch (Exception ex) {
            out.put("online", false);
            out.put("latencyMs", 0L);
            out.put("error", ex.getMessage());
            out.put("connections", 0L);
            out.put("channels", 0L);
            out.put("consumers", 0L);
            out.put("queueCount", 0L);
            out.put("totalMessages", 0L);
            out.put("messagesReady", 0L);
            out.put("messagesUnacked", 0L);
            out.put("publishRate", 0.0);
            out.put("deliverRate", 0.0);
            out.put("dlqMessages", 0L);
            out.put("queues", List.of());
            return out;
        }
    }

    private record RedisTarget(String name, String host, int port, String password) {}
    private record RabbitTarget(String name, String httpUrl, String username, String password) {}

    private RedisTarget resolveRedisTarget() {
        if (jdbc != null) {
            try {
                List<Map<String, Object>> rows = jdbc.queryForList("""
                        SELECT name, endpoint, secret_cipher
                          FROM sys_infra
                         WHERE kind = 'REDIS' AND enabled = 1
                         ORDER BY updated_at DESC LIMIT 1
                        """);
                if (!rows.isEmpty()) {
                    Map<String, Object> r = rows.get(0);
                    String ep = String.valueOf(r.getOrDefault("endpoint", "")).trim()
                            .replaceFirst("^rediss?://", "");
                    String host = ep;
                    int port = 6379;
                    int colon = ep.lastIndexOf(':');
                    if (colon > 0) {
                        host = ep.substring(0, colon);
                        port = (int) parseLongSafe(ep.substring(colon + 1));
                        if (port <= 0) port = 6379;
                    }
                    String pwd = decryptIfPresent(r.get("secret_cipher"));
                    return new RedisTarget(String.valueOf(r.getOrDefault("name", "Redis")), host, port, pwd);
                }
            } catch (Exception ignored) {
            }
        }
        if (dockerDiscovery != null) {
            var discovered = dockerDiscovery.discoverMiddleware("REDIS");
            if (discovered.isPresent()) {
                var mw = discovered.get();
                return new RedisTarget(mw.name(), mw.host(), mw.port(), defaultRedisPassword);
            }
        }
        return new RedisTarget("默认 Redis 缓存", defaultRedisHost, defaultRedisPort, defaultRedisPassword);
    }

    private RabbitTarget resolveRabbitTarget() {
        if (jdbc != null) {
            try {
                List<Map<String, Object>> rows = jdbc.queryForList("""
                        SELECT name, endpoint, username, secret_cipher, params_json
                          FROM sys_infra
                         WHERE kind = 'RABBITMQ' AND enabled = 1
                         ORDER BY updated_at DESC LIMIT 1
                        """);
                if (!rows.isEmpty()) {
                    Map<String, Object> r = rows.get(0);
                    String ep = String.valueOf(r.getOrDefault("endpoint", "")).trim();
                    String httpUrl = deriveRabbitHttpUrl(ep, r.get("params_json"));
                    String user = blankTo((String) r.get("username"), defaultMqUser);
                    String pass = decryptIfPresent(r.get("secret_cipher"));
                    if (pass.isEmpty()) pass = defaultMqPass;
                    return new RabbitTarget(String.valueOf(r.getOrDefault("name", "RabbitMQ")), httpUrl, user, pass);
                }
            } catch (Exception ignored) {
            }
        }
        if (dockerDiscovery != null) {
            var discovered = dockerDiscovery.discoverMiddleware("RABBITMQ");
            if (discovered.isPresent()) {
                var mw = discovered.get();
                return new RabbitTarget(mw.name(), "http://" + mw.host() + ":" + mw.port(), defaultMqUser, defaultMqPass);
            }
        }
        return new RabbitTarget("默认 RabbitMQ 总线", defaultMqHttpUrl, defaultMqUser, defaultMqPass);
    }

    private String deriveRabbitHttpUrl(String endpoint, Object paramsJson) {
        if (paramsJson != null && !String.valueOf(paramsJson).isBlank()) {
            try {
                Map<String, Object> p = mapper.readValue(String.valueOf(paramsJson), new TypeReference<>() {});
                Object mgmt = p.get("managementUrl");
                if (mgmt != null && !String.valueOf(mgmt).isBlank()) {
                    return String.valueOf(mgmt).trim().replaceAll("/+$", "");
                }
            } catch (Exception ignored) {
            }
        }
        String clean = endpoint.replaceFirst("^amqps?://", "");
        if (clean.startsWith("http://") || clean.startsWith("https://")) {
            return clean.replaceAll("/+$", "");
        }
        String host = clean.contains(":") ? clean.substring(0, clean.lastIndexOf(':')) : clean;
        if (host.isBlank()) host = "127.0.0.1";
        return "http://" + host + ":15672";
    }

    private String decryptIfPresent(Object cipherObj) {
        if (secrets == null || cipherObj == null || String.valueOf(cipherObj).isBlank()) {
            return "";
        }
        try {
            String plain = secrets.decrypt(String.valueOf(cipherObj));
            return plain == null ? "" : plain;
        } catch (Exception ignored) {
            return "";
        }
    }

    private Map<String, Object> getJsonMap(String url, String authHeader) throws IOException {
        String body = httpGet(url, authHeader);
        return mapper.readValue(body, new TypeReference<>() {});
    }

    private List<Map<String, Object>> getJsonList(String url, String authHeader) throws IOException {
        String body = httpGet(url, authHeader);
        return mapper.readValue(body, new TypeReference<>() {});
    }

    private String httpGet(String url, String authHeader) throws IOException {
        try {
            HttpRequest req = HttpRequest.newBuilder(URI.create(url))
                    .timeout(Duration.ofSeconds(3))
                    .header("Authorization", authHeader)
                    .header("Accept", "application/json")
                    .GET()
                    .build();
            HttpResponse<String> resp = httpClient.send(req, HttpResponse.BodyHandlers.ofString());
            if (resp.statusCode() < 200 || resp.statusCode() >= 300) {
                throw new IOException("HTTP " + resp.statusCode());
            }
            return resp.body();
        } catch (InterruptedException ex) {
            Thread.currentThread().interrupt();
            throw new IOException("请求中断", ex);
        }
    }

    private static void writeResp(OutputStream out, String... args) throws IOException {
        ByteArrayOutputStream buf = new ByteArrayOutputStream();
        buf.write(("*" + args.length + "\r\n").getBytes(StandardCharsets.US_ASCII));
        for (String arg : args) {
            byte[] bytes = arg.getBytes(StandardCharsets.UTF_8);
            buf.write(("$" + bytes.length + "\r\n").getBytes(StandardCharsets.US_ASCII));
            buf.write(bytes);
            buf.write("\r\n".getBytes(StandardCharsets.US_ASCII));
        }
        out.write(buf.toByteArray());
        out.flush();
    }

    private static String readLine(InputStream in) throws IOException {
        ByteArrayOutputStream baos = new ByteArrayOutputStream();
        int prev = -1;
        int cur;
        while ((cur = in.read()) != -1) {
            if (prev == '\r' && cur == '\n') {
                byte[] bytes = baos.toByteArray();
                return new String(bytes, 0, bytes.length - 1, StandardCharsets.UTF_8);
            }
            baos.write(cur);
            prev = cur;
        }
        return baos.size() == 0 ? null : baos.toString(StandardCharsets.UTF_8);
    }

    private static byte[] readExact(InputStream in, int length) throws IOException {
        byte[] data = new byte[length];
        int offset = 0;
        while (offset < length) {
            int n = in.read(data, offset, length - offset);
            if (n == -1) throw new IOException("Unexpected EOF from Redis");
            offset += n;
        }
        return data;
    }

    @SuppressWarnings("unchecked")
    private static Map<String, Object> asMap(Object obj) {
        return obj instanceof Map<?, ?> m ? (Map<String, Object>) m : Map.of();
    }

    private static long asLong(Object obj) {
        return obj instanceof Number n ? n.longValue() : parseLongSafe(obj == null ? null : String.valueOf(obj));
    }

    private static double asDouble(Object obj) {
        return obj instanceof Number n ? n.doubleValue() : parseDoubleSafe(obj == null ? null : String.valueOf(obj));
    }

    private static long parseLongSafe(String s) {
        if (s == null || s.isBlank()) return 0L;
        try {
            return Long.parseLong(s.trim());
        } catch (NumberFormatException ignored) {
            return 0L;
        }
    }

    private static double parseDoubleSafe(String s) {
        if (s == null || s.isBlank()) return 0.0;
        try {
            return Double.parseDouble(s.trim());
        } catch (NumberFormatException ignored) {
            return 0.0;
        }
    }

    private static double round2(double v) {
        return Math.round(v * 100.0) / 100.0;
    }

    private static String blankTo(String v, String fallback) {
        return (v == null || v.isBlank()) ? fallback : v.trim();
    }
}
