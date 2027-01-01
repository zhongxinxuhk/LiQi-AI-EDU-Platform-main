package cn.sec.hn.lqedu.console.middleware;

import com.sun.net.httpserver.HttpServer;
import org.junit.jupiter.api.Test;

import java.io.BufferedReader;
import java.io.InputStreamReader;
import java.io.OutputStream;
import java.net.InetSocketAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.charset.StandardCharsets;
import java.util.List;
import java.util.Map;

import static org.assertj.core.api.Assertions.assertThat;

class MiddlewareTelemetryTest {

    @Test
    @SuppressWarnings("unchecked")
    void collectsRedisInfoAndRabbitMqPerformanceMetricsWithHistory() throws Exception {
        String fakeInfo = """
                # Server
                redis_version:7.4.1
                uptime_in_seconds:86400
                # Clients
                connected_clients:18
                blocked_clients:0
                # Memory
                used_memory:134217728
                used_memory_human:128.00M
                maxmemory:536870912
                maxmemory_human:512.00M
                mem_fragmentation_ratio:1.12
                # Stats
                instantaneous_ops_per_sec:420
                keyspace_hits:950
                keyspace_misses:50
                evicted_keys:0
                expired_keys:120
                # Persistence
                aof_enabled:1
                # Keyspace
                db0:keys=345,expires=345,avg_ttl=25000
                """;

        try (ServerSocket redisStub = new ServerSocket(0)) {
            int redisPort = redisStub.getLocalPort();
            Thread redisThread = new Thread(() -> {
                try (Socket s = redisStub.accept()) {
                    BufferedReader in = new BufferedReader(new InputStreamReader(s.getInputStream(), StandardCharsets.UTF_8));
                    OutputStream out = s.getOutputStream();
                    for (int cmdIdx = 0; cmdIdx < 2; cmdIdx++) {
                        String hdr = in.readLine();
                        if (hdr == null || !hdr.startsWith("*")) break;
                        int argc = Integer.parseInt(hdr.substring(1));
                        String cmd = "";
                        for (int i = 0; i < argc; i++) {
                            in.readLine();
                            String val = in.readLine();
                            if (i == 0) cmd = val;
                        }
                        if ("PING".equalsIgnoreCase(cmd)) {
                            out.write("+PONG\r\n".getBytes(StandardCharsets.UTF_8));
                        } else if ("INFO".equalsIgnoreCase(cmd)) {
                            byte[] bytes = fakeInfo.getBytes(StandardCharsets.UTF_8);
                            out.write(("$" + bytes.length + "\r\n").getBytes(StandardCharsets.UTF_8));
                            out.write(bytes);
                            out.write("\r\n".getBytes(StandardCharsets.UTF_8));
                        }
                        out.flush();
                    }
                } catch (Exception ignored) {
                }
            });
            redisThread.setDaemon(true);
            redisThread.start();

            HttpServer rabbitStub = HttpServer.create(new InetSocketAddress("127.0.0.1", 0), 0);
            rabbitStub.createContext("/api/overview", ex -> {
                byte[] body = """
                        {
                          "rabbitmq_version":"4.0.5",
                          "erlang_version":"27.1",
                          "object_totals":{"connections":6,"channels":12,"consumers":8,"exchanges":9,"queues":6},
                          "queue_totals":{"messages":14,"messages_ready":11,"messages_unacknowledged":3},
                          "message_stats":{"publish_details":{"rate":36.5},"deliver_get_details":{"rate":35.2}}
                        }
                        """.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
                ex.close();
            });
            rabbitStub.createContext("/api/queues", ex -> {
                byte[] body = """
                        [
                          {"name":"q.lab.evaluation","vhost":"/","state":"running","messages":10,"messages_ready":8,"messages_unacknowledged":2,"consumers":4,"memory":65536,"message_stats":{"publish_details":{"rate":20.0},"deliver_get_details":{"rate":19.5}}},
                          {"name":"lqedu.dlq","vhost":"/","state":"running","messages":2,"messages_ready":2,"messages_unacknowledged":0,"consumers":0,"memory":16384,"message_stats":{"publish_details":{"rate":0.0},"deliver_get_details":{"rate":0.0}}}
                        ]
                        """.getBytes(StandardCharsets.UTF_8);
                ex.sendResponseHeaders(200, body.length);
                ex.getResponseBody().write(body);
                ex.close();
            });
            rabbitStub.start();
            try {
                String mqUrl = "http://127.0.0.1:" + rabbitStub.getAddress().getPort();
                MiddlewareTelemetryService svc = new MiddlewareTelemetryService(
                        "127.0.0.1", redisPort, "", mqUrl, "lqedu", "secret");

                Map<String, Object> snap = svc.collectAndRecord();
                Map<String, Object> redis = (Map<String, Object>) snap.get("redis");
                assertThat(redis.get("online")).isEqualTo(true);
                assertThat(redis.get("version")).isEqualTo("7.4.1");
                assertThat(redis.get("opsPerSec")).isEqualTo(420L);
                assertThat(redis.get("hitRate")).isEqualTo(95.0);
                assertThat(redis.get("memoryUsagePercent")).isEqualTo(25.0);
                assertThat(redis.get("totalKeys")).isEqualTo(345L);
                assertThat(redis.get("aofEnabled")).isEqualTo(true);

                Map<String, Object> mq = (Map<String, Object>) snap.get("rabbitmq");
                assertThat(mq.get("online")).isEqualTo(true);
                assertThat(mq.get("version")).isEqualTo("4.0.5");
                assertThat(mq.get("publishRate")).isEqualTo(36.5);
                assertThat(mq.get("deliverRate")).isEqualTo(35.2);
                assertThat(mq.get("dlqMessages")).isEqualTo(2L);
                assertThat((List<?>) mq.get("queues")).hasSize(2);
                assertThat((List<?>) snap.get("history")).hasSize(1);
            } finally {
                rabbitStub.stop(0);
            }
        }
    }
}
