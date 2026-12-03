package cn.sec.hn.lqedu.scheduler.config;

import org.flywaydb.core.Flyway;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;

import javax.sql.DataSource;

/**
 * 调度器 sched schema 迁移入口。
 *
 * <p>Spring Boot 4.2 的 Flyway 自动配置位于独立 starter；本模块只依赖
 * flyway-core，因此显式执行迁移，保证 sched.job 等运行态表在启动时就绪。
 */
@Configuration
public class SchedulerFlywayConfig {

    @Bean
    public Flyway schedulerFlyway(DataSource dataSource,
                                  @Value("${spring.flyway.enabled:true}") boolean enabled) {
        Flyway flyway = Flyway.configure()
                .dataSource(dataSource)
                .schemas("sched")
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
