package cn.sec.hn.lqedu.common.tracing;

import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.autoconfigure.AutoConfiguration;
import org.springframework.boot.autoconfigure.condition.ConditionalOnClass;
import org.springframework.boot.autoconfigure.condition.ConditionalOnMissingBean;
import org.springframework.boot.autoconfigure.condition.ConditionalOnProperty;
import org.springframework.boot.autoconfigure.condition.ConditionalOnWebApplication;
import org.springframework.context.annotation.Bean;

/**
 * 全平台分布式链路追踪自动配置（ACR-31）：
 * 默认启用 W3C traceparent 传播与 MDC 注入；配置 lqedu.tracing.otlp-endpoint 后向 Tempo 上报 OTLP/HTTP Span。
 */
@AutoConfiguration
@ConditionalOnWebApplication(type = ConditionalOnWebApplication.Type.SERVLET)
@ConditionalOnClass(name = "jakarta.servlet.Filter")
@ConditionalOnProperty(prefix = "lqedu.tracing", name = "enabled", havingValue = "true", matchIfMissing = true)
public class TracingAutoConfiguration {

    @Bean
    @ConditionalOnMissingBean
    public OtlpSpanExporter otlpSpanExporter(
            @Value("${spring.application.name:lqedu-service}") String serviceName,
            @Value("${lqedu.tracing.otlp-endpoint:}") String otlpEndpoint,
            @Value("${lqedu.tracing.sync-export:false}") boolean syncExport) {
        return new OtlpSpanExporter(serviceName, otlpEndpoint, syncExport);
    }

    @Bean
    @ConditionalOnMissingBean
    public TracingServletFilter tracingServletFilter(OtlpSpanExporter otlpSpanExporter) {
        return new TracingServletFilter(otlpSpanExporter);
    }
}
