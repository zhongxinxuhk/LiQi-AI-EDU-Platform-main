package cn.sec.hn.lqedu.config;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.context.annotation.Primary;
import org.springframework.jdbc.core.JdbcTemplate;

import javax.sql.DataSource;

/**
 * IAM 的“默认库”用于组织、身份源、SMTP 等运行期配置；登录/用户链路使用
 * {@link cn.sec.hn.lqedu.iam.IamUserDataSource} 做运行期主备切换。
 */
@Configuration
public class IamDefaultDataSourceConfig {

    @Bean(name = "iamDefaultDataSource")
    @Primary
    public HikariDataSource iamDefaultDataSource(
            @Value("${spring.datasource.url}") String url,
            @Value("${spring.datasource.username:}") String username,
            @Value("${spring.datasource.password:}") String password,
            @Value("${spring.datasource.driver-class-name:org.postgresql.Driver}") String driver,
            @Value("${spring.datasource.hikari.maximum-pool-size:5}") int maximumPoolSize,
            @Value("${spring.datasource.hikari.connection-timeout:3000}") long connectionTimeout) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(url);
        config.setUsername(username);
        config.setPassword(password == null ? "" : password);
        if (driver != null && !driver.isBlank()) {
            config.setDriverClassName(driver);
        }
        config.setPoolName("iam-default");
        config.setMaximumPoolSize(maximumPoolSize);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(connectionTimeout);
        config.setValidationTimeout(1_000);
        config.setConnectionTestQuery("SELECT 1");
        return new HikariDataSource(config);
    }

    @Bean(name = "iamDefaultJdbcTemplate")
    @Primary
    public JdbcTemplate iamDefaultJdbcTemplate(
            @Qualifier("iamDefaultDataSource") DataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }
}