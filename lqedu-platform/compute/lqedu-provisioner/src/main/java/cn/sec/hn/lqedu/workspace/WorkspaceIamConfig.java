package cn.sec.hn.lqedu.workspace;

import cn.sec.hn.lqedu.iam.IamRepository;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.jdbc.core.JdbcTemplate;

/**
 * 只装配 IAM 的用户查询仓库，不扫描 IAM 的 SecurityConfig / Controller。
 */
@Configuration
public class WorkspaceIamConfig {

    @Bean
    public IamRepository iamRepository(JdbcTemplate jdbcTemplate) {
        return new IamRepository(jdbcTemplate, jdbcTemplate);
    }
}
