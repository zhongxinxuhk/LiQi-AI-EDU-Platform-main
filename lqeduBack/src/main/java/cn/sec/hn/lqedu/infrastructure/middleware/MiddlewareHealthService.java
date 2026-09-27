package cn.sec.hn.lqedu.infrastructure.middleware;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.amqp.rabbit.connection.ConnectionFactory;
import org.springframework.data.redis.core.RedisCallback;
import org.springframework.data.redis.core.StringRedisTemplate;
import org.springframework.stereotype.Service;

import javax.sql.DataSource;
import java.sql.Connection;
import java.sql.ResultSet;
import java.sql.Statement;
import java.util.List;

@Service
public class MiddlewareHealthService {

    private static final Logger log = LoggerFactory.getLogger(MiddlewareHealthService.class);

    private final DataSource dataSource;
    private final StringRedisTemplate redisTemplate;
    private final ConnectionFactory rabbitConnectionFactory;

    public MiddlewareHealthService(
            DataSource dataSource,
            StringRedisTemplate redisTemplate,
            ConnectionFactory rabbitConnectionFactory
    ) {
        this.dataSource = dataSource;
        this.redisTemplate = redisTemplate;
        this.rabbitConnectionFactory = rabbitConnectionFactory;
    }

    public MiddlewareHealthResponse checkAll() {
        return MiddlewareHealthResponse.of(List.of(
                check("postgresql", this::checkPostgreSql),
                check("redis", this::checkRedis),
                check("rabbitmq", this::checkRabbitMq)
        ));
    }

    private MiddlewareComponentHealth check(String name, MiddlewareChecker checker) {
        long start = System.nanoTime();
        try {
            checker.run();
            return MiddlewareComponentHealth.up(name, elapsedMillis(start));
        } catch (Exception exception) {
            // 细节只进服务端日志，响应体保持脱敏（不泄露主机 / 库名 / 连接串 / 账号）
            log.warn("Middleware health check failed: component={}", name, exception);
            return MiddlewareComponentHealth.down(name, elapsedMillis(start));
        }
    }

    private void checkPostgreSql() throws Exception {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("select 1")) {
            if (!resultSet.next()) {
                throw new IllegalStateException("PostgreSQL validation query returned no rows");
            }
        }
    }

    private void checkRedis() {
        String pong = redisTemplate.execute((RedisCallback<String>) connection -> connection.ping());
        if (!"PONG".equalsIgnoreCase(pong)) {
            throw new IllegalStateException("Redis ping did not return PONG");
        }
    }

    private void checkRabbitMq() {
        try (org.springframework.amqp.rabbit.connection.Connection ignored =
                     rabbitConnectionFactory.createConnection()) {
            // 连接建立成功即视为健康
        }
    }

    private long elapsedMillis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    @FunctionalInterface
    private interface MiddlewareChecker {
        void run() throws Exception;
    }
}
