package cn.sec.hn.lqedu.lab.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * 实验教学域 lab schema 迁移入口 [TD-7.1]。
 */
@Configuration
public class LabFlywayConfig {

    @Bean
    public Flyway labFlyway(DataSource dataSource,
                            @Value("${spring.flyway.enabled:true}") boolean enabled) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas("lab")
                .createSchemas(true)
                .locations("classpath:db/migration")
                .baselineOnMigrate(true)
                .baselineVersion("0")
                .load();
        if (enabled) {
            flyway.migrate();
        }
        return flyway;
    }
}
