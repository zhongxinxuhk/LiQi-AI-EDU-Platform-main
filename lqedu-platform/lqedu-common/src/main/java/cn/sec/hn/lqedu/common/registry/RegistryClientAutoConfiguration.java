package cn.sec.hn.lqedu.common.registry;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * 服务自注册的可选 starter：默认关闭，由各服务显式打开 lqedu.registry.enabled。
 */
@AutoConfiguration
@ConditionalOnWebApplication
@ConditionalOnProperty(prefix = "lqedu.registry", name = "enabled", havingValue = "true")
public class RegistryClientAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public RegistryManifestReporter registryManifestReporter(
            @Value("${lqedu.registry.console-url:http://127.0.0.1:8099}") String consoleUrl,
            @Value("${lqedu.registry.internal-token:forge-console-internal-dev-token}") String token,
            @Value("${lqedu.registry.service-code:${spring.application.name:unknown}}") String code,
            @Value("${lqedu.registry.service-name:${spring.application.name:unknown}}") String name,
            @Value("${lqedu.registry.version:0.1.0}") String version,
            @Value("${lqedu.registry.advertise-host:auto}") String host,
            @Value("${lqedu.registry.internal-host:}") String internalHost,
            @Value("${lqedu.registry.scheme:http}") String scheme,
            @Value("${lqedu.registry.health-path:/actuator/health}") String healthPath,
            @Value("${lqedu.registry.app-code:platform}") String appCode,
            @Value("${lqedu.registry.domain:}") String domain,
            @Value("${lqedu.registry.tier:PLATFORM}") String tier,
            @Value("${lqedu.registry.owner:platform}") String owner,
            @Value("${lqedu.registry.api-prefix:}") String apiPrefix,
            @Value("${lqedu.registry.heartbeat-ms:10000}") long heartbeatMs,
            @Value("${server.port:0}") int port) {
        return new RegistryManifestReporter(consoleUrl, token, code, name, version, host, internalHost,
                scheme, healthPath, appCode, domain, tier, owner, apiPrefix, heartbeatMs, port);
    }
}
