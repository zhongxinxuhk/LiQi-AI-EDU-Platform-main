package cn.sec.hn.lqedu.common.middleware;

import cn.sec.hn.lqedu.common.cache.LqeduRedisClient;
import cn.sec.hn.lqedu.common.mq.LqeduRabbitPublisher;
import cn.sec.hn.lqedu.common.mq.MqTopologyStandard;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.context.annotation.Bean;

/**
 * 全平台共享 Redis 缓存与 RabbitMQ 事件总线自动装配（LQEDU-STD-MW-001）。
 */
@AutoConfiguration
public class MiddlewareClientAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public LqeduRedisClient lqeduRedisClient(
            @Value("${lqedu.redis.enabled:${LQEDU_REDIS_ENABLED:false}}") boolean enabled,
            @Value("${lqedu.redis.host:${LQEDU_REDIS_HOST:127.0.0.1}}") String host,
            @Value("${lqedu.redis.port:${LQEDU_REDIS_PORT:6379}}") int port,
            @Value("${lqedu.redis.password:${LQEDU_REDIS_PASSWORD:}}") String password,
            @Value("${lqedu.redis.timeout-ms:${LQEDU_REDIS_TIMEOUT_MS:250}}") int timeoutMs
    ) {
        return new LqeduRedisClient(enabled, host, port, password, timeoutMs);
    }

    @Bean
    @ConditionalOnMissingBean
    public LqeduRabbitPublisher lqeduRabbitPublisher(
            @Value("${lqedu.mq.enabled:${LQEDU_MQ_ENABLED:false}}") boolean enabled,
            @Value("${lqedu.mq.http-url:${LQEDU_MQ_HTTP_URL:http://127.0.0.1:15672}}") String httpUrl,
            @Value("${lqedu.mq.exchange:${LQEDU_MQ_EXCHANGE:" + MqTopologyStandard.EXCHANGE_EVENTS + "}}") String exchange,
            @Value("${lqedu.mq.username:${LQEDU_MQ_USER:lqedu}}") String username,
            @Value("${lqedu.mq.password:${LQEDU_MQ_PASS:}}") String password,
            @Value("${spring.application.name:lqedu-service}") String appName
    ) {
        return new LqeduRabbitPublisher(enabled, httpUrl, exchange, username, password, appName);
    }
}
