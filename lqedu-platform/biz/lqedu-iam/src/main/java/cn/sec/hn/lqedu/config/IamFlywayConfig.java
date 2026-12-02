package cn.sec.hn.lqedu.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * IAM 自有 schema 的迁移入口。
 *
 * <p>Spring Boot 4.2 的 Flyway 自动配置由独立模块提供；IAM 只依赖 flyway-core，
 * 因此在这里显式执行迁移，避免服务启动后 app_user 等表缺失。</p>
 */
@Configuration
public class IamFlywayConfig {

    @Bean
    public Flyway iamFlyway(DataSource dataSource,
                            @Value("${spring.flyway.enabled:true}") boolean enabled) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
        if (enabled && supportsMigration(dataSource)) {
            flyway.migrate();
        }
        return flyway;
    }

    private boolean supportsMigration(DataSource dataSource) {
        try (var connection = dataSource.getConnection()) {
            String product = connection.getMetaData().getDatabaseProductName();
            return "PostgreSQL".equalsIgnoreCase(product) || product.toLowerCase().contains("kingbase");
        } catch (Exception ignored) {
            return false;
        }
    }

    @Bean
    public InitializingBean iamFlywayCheck(Flyway flyway) {
        return () -> {
            if (flyway.info().applied().length > 0) {
                // 有迁移历史时才校验，避免 H2 单元测试的空库报错。
                flyway.validate();
            }
        };
    }
}