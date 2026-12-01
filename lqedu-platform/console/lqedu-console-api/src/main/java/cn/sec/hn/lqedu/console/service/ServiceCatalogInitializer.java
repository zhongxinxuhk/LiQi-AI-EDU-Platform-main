package cn.sec.hn.lqedu.console.service;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * 首次启动补齐 11 个固定服务项；已配置的主机地址保持不变。
 */
@Component
public class ServiceCatalogInitializer {

    private final JdbcTemplate jdbc;

    public ServiceCatalogInitializer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    public synchronized void ensureCatalog() {
        for (ServiceCatalog.Entry entry : ServiceCatalog.ENTRIES) {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sys_service WHERE code = ?", Integer.class, entry.code());
            if (count == null || count == 0) {
                jdbc.update("""
                        INSERT INTO sys_service(id, code, name, endpoint, protocol, port, health_path,
                                                description, enabled, state, created_at, updated_at, version)
                        VALUES (?, ?, ?, '', ?, ?, ?, ?, 0, 'UNKNOWN',
                                datetime('now'), datetime('now'), 0)
                        """, UUID.randomUUID().toString(), entry.code(), entry.name(), entry.protocol(),
                        entry.port(), entry.healthPath(), entry.description());
            } else {
                jdbc.update("""
                        UPDATE sys_service SET name = ?, protocol = ?, port = ?, health_path = ?,
                               description = ?, updated_at = datetime('now')
                        WHERE code = ?
                        """, entry.name(), entry.protocol(), entry.port(), entry.healthPath(),
                        entry.description(), entry.code());
            }
        }
    }
}