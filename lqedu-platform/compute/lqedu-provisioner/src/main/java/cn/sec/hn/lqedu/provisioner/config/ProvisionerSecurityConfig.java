package cn.sec.hn.lqedu.provisioner.config;

import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.security.config.annotation.web.builders.HttpSecurity;
import org.springframework.security.config.annotation.web.configurers.AbstractHttpConfigurer;
import org.springframework.security.web.SecurityFilterChain;

/**
 * 供给器是网关内部服务：保留 Basic 认证，关闭浏览器表单场景的 CSRF。
 *
 * <p>IAM 的 SecurityConfig 不随本模块扫描，避免把 IAM 的登录接口和用户体系带进来。
 */
@Configuration
public class ProvisionerSecurityConfig {

    @Bean
    public SecurityFilterChain provisionerSecurity(HttpSecurity http) throws Exception {
        return http
                .csrf(AbstractHttpConfigurer::disable)
                .authorizeHttpRequests(authorize -> authorize
                        .requestMatchers("/actuator/health").permitAll()
                        .anyRequest().authenticated()
                )
                .httpBasic(httpBasic -> {
                })
                .build();
    }
}
