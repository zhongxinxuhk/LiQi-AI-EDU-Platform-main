package cn.sec.hn.lqedu.infrastructure.middleware;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.boot.ApplicationArguments;
import org.springframework.boot.ApplicationRunner;
import org.springframework.stereotype.Component;

@Component
public class MiddlewareStartupVerifier implements ApplicationRunner {

    private static final Logger log = LoggerFactory.getLogger(MiddlewareStartupVerifier.class);

    private final MiddlewareHealthService middlewareHealthService;
    private final boolean verifyOnStartup;
    private final boolean failFast;

    public MiddlewareStartupVerifier(
            MiddlewareHealthService middlewareHealthService,
            @Value("${lqedu.middleware.verify-on-startup:true}") boolean verifyOnStartup,
            @Value("${lqedu.middleware.fail-fast:true}") boolean failFast
    ) {
        this.middlewareHealthService = middlewareHealthService;
        this.verifyOnStartup = verifyOnStartup;
        this.failFast = failFast;
    }

    @Override
    public void run(ApplicationArguments args) {
        if (!verifyOnStartup) {
            log.info("Middleware startup verification is disabled.");
            return;
        }

        MiddlewareHealthResponse response = middlewareHealthService.checkAll();
        response.components().forEach(component -> log.info(
                "Middleware {} status={}, latency={}ms, detail={}, error={}",
                component.name(),
                component.status(),
                component.latencyMs(),
                component.detail(),
                component.error()
        ));

        if (!response.allUp() && failFast) {
            throw new IllegalStateException("Required middleware is not fully connected: " + response);
        }
    }
}
