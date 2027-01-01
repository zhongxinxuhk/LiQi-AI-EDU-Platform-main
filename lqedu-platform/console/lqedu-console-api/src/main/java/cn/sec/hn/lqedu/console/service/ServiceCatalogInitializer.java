package cn.sec.hn.lqedu.console.service;

import org.springframework.boot.context.event.ApplicationReadyEvent;
import org.springframework.context.event.EventListener;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

import java.util.UUID;

/**
 * 首次启动补齐 10 个固定服务项（基座前后端统一为 console-api）；
 * 自动清理历史拆分的 console-web 存量记录，已配置的主机地址保持不变。
 */
@Component
public class ServiceCatalogInitializer {

    private final JdbcTemplate jdbc;

    public ServiceCatalogInitializer(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    @EventListener(ApplicationReadyEvent.class)
    public synchronized void ensureCatalog() {
        // 清理历史拆分的底座控制台前端及旧单体教学前端记录，升级为三端独立门户编目
        jdbc.update("DELETE FROM sys_service WHERE code IN ('console-web', 'teaching-web')");

        for (ServiceCatalog.Entry entry : ServiceCatalog.ENTRIES) {
            Integer count = jdbc.queryForObject(
                    "SELECT COUNT(*) FROM sys_service WHERE code = ?", Integer.class, entry.code());
            if (count == null || count == 0) {
                jdbc.update("""
                        INSERT INTO sys_service(id, app_id, code, name, endpoint, protocol, port,
                                                health_path, description, enabled, state, drift_state,
                                                lifecycle, created_at, updated_at, version)
                        VALUES (?, 'platform', ?, ?, '', ?, ?, ?, ?, 0, 'UNKNOWN', 'DRIFT',
                                'ACTIVE', datetime('now'), datetime('now'), 0)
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