package cn.sec.hn.lqedu.infrastructure.middleware;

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
            String detail = checker.get();
            return MiddlewareComponentHealth.up(name, elapsedMillis(start), detail);
        } catch (Exception exception) {
            return MiddlewareComponentHealth.down(name, elapsedMillis(start), exception);
        }
    }

    private String checkPostgreSql() throws Exception {
        try (Connection connection = dataSource.getConnection();
             Statement statement = connection.createStatement();
             ResultSet resultSet = statement.executeQuery("select current_database(), current_user")) {
            if (!resultSet.next()) {
                throw new IllegalStateException("PostgreSQL validation query returned no rows");
            }
            return "database=" + resultSet.getString(1) + ", user=" + resultSet.getString(2);
        }
    }

    private String checkRedis() {
        String pong = redisTemplate.execute((RedisCallback<String>) connection -> connection.ping());
        if (!"PONG".equalsIgnoreCase(pong)) {
            throw new IllegalStateException("Redis ping returned " + pong);
        }
        return "ping=" + pong;
    }

    private String checkRabbitMq() {
        try (org.springframework.amqp.rabbit.connection.Connection connection =
                     rabbitConnectionFactory.createConnection()) {
            return "connected=true";
        }
    }

    private long elapsedMillis(long start) {
        return (System.nanoTime() - start) / 1_000_000;
    }

    @FunctionalInterface
    private interface MiddlewareChecker {
        String get() throws Exception;
    }
}
