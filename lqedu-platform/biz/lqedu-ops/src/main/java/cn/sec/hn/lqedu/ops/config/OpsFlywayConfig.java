package cn.sec.hn.lqedu.ops.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * 业务运营中后台 ops schema 独立迁移入口。
 */
@Configuration
public class OpsFlywayConfig {

    @Bean
    public Flyway opsFlyway(DataSource dataSource,
                            @Value("${spring.flyway.enabled:true}") boolean enabled) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas("ops")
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
