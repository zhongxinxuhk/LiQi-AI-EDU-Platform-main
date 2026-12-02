package cn.sec.hn.lqedu.config;

import cn.sec.hn.lqedu.audit.AuditOperationInterceptor;
import org.springframework.context.annotation.Bean;
import org.springframework.context.annotation.Configuration;
import org.springframework.web.client.RestClient;
import org.springframework.web.servlet.config.annotation.InterceptorRegistry;
import org.springframework.web.servlet.config.annotation.WebMvcConfigurer;

@Configuration
public class WebConfig implements WebMvcConfigurer {
    private final AuditOperationInterceptor auditOperationInterceptor;

    public WebConfig(AuditOperationInterceptor auditOperationInterceptor) {
        this.auditOperationInterceptor = auditOperationInterceptor;
    }

    @Bean
    RestClient.Builder restClientBuilder() {
        return RestClient.builder();
    }

    @Override
    public void addInterceptors(InterceptorRegistry registry) {
        registry.addInterceptor(auditOperationInterceptor)
                .addPathPatterns("/api/**");
    }
}
