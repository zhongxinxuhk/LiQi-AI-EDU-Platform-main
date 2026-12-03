package cn.sec.hn.lqedu.console.service;

import cn.sec.hn.lqedu.console.registry.RegistryService;
import org.springframework.scheduling.annotation.Scheduled;
import org.springframework.stereotype.Component;

/**
 * 已配置服务的持续主动探测；实例心跳由 RegistryService 维护。
 * 双通道结果统一回写 sys_service_instance / sys_health_minute。
 */
@Component
public class ServiceHealthMonitor {

    private final RegistryService registry;

    public ServiceHealthMonitor(RegistryService registry) {
        this.registry = registry;
    }

    @Scheduled(fixedDelayString = "${lqedu.console.monitor.interval-ms:15000}",
            initialDelayString = "${lqedu.console.monitor.initial-delay-ms:8000}")
    public void checkAll() {
        registry.probeConfiguredServices();
    }
}
