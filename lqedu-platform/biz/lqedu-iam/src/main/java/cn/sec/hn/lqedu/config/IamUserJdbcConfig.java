package cn.sec.hn.lqedu.config;

import cn.sec.hn.lqedu.iam.IamUserDataSource;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.jdbc.datasource.DataSourceTransactionManager;
import org.springframework.transaction.PlatformTransactionManager;

/**
 * 登录/用户链路专用的 JdbcTemplate 与事务管理器。
 */
@Configuration
public class IamUserJdbcConfig {

    @Bean(name = "iamUserJdbcTemplate")
    public JdbcTemplate iamUserJdbcTemplate(IamUserDataSource dataSource) {
        return new JdbcTemplate(dataSource);
    }

    @Bean(name = "iamUserTransactionManager")
    public PlatformTransactionManager iamUserTransactionManager(IamUserDataSource dataSource) {
        return new DataSourceTransactionManager(dataSource);
    }
}