package cn.sec.hn.lqedu.provisioner.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * 供给器 provisioner schema 迁移入口。
 *
 * <p>工作区运行态单独放在 provisioner schema，不改 IAM 的公共会话表；
 * Spring Boot 4.2 的 Flyway 自动配置不在本模块依赖中，因此显式执行。
 */
@Configuration
public class ProvisionerFlywayConfig {

    @Bean
    public Flyway provisionerFlyway(DataSource dataSource,
                                    @Value("${spring.flyway.enabled:true}") boolean enabled) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas("provisioner")
                .createSchemas(true)
                .locations("classpath:db/provisioner")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
        if (enabled) {
            flyway.migrate();
        }
        return flyway;
    }
}
