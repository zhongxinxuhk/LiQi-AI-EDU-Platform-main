package cn.sec.hn.lqedu.audit;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.nio.charset.StandardCharsets;
import java.sql.Connection;
import java.util.List;

/**
 * 审计域 PostgreSQL 幂等 Schema 初始化器：
 * 在开启 lqedu.flyway.enabled=true 时自动执行 V4/V18 审计建表脚本，不与 IAM 的 Flyway 历史表冲突。
 */
@Component
public class AuditSchemaInitializer implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(AuditSchemaInitializer.class);
    private static final List<String> MIGRATIONS = List.of(
            "db/migration/V4__audit_logs.sql",
            "db/migration/V18__audit_org_tenant.sql"
    );

    private final DataSource dataSource;
    private final boolean enabled;

    public AuditSchemaInitializer(
            DataSource dataSource,
            @Value("${lqedu.flyway.enabled:false}") boolean enabled
    ) {
        this.dataSource = dataSource;
        this.enabled = enabled;
    }

    @Override
    public void afterPropertiesSet() throws Exception {
        if (!enabled) {
            return;
        }
        try (Connection conn = dataSource.getConnection()) {
            String product = conn.getMetaData().getDatabaseProductName();
            if (!"PostgreSQL".equalsIgnoreCase(product) && !product.toLowerCase().contains("kingbase")) {
                return;
            }
            try (var st = conn.createStatement()) {
                st.execute("SELECT pg_advisory_lock(7704502)");
            }
            try {
                for (String path : MIGRATIONS) {
                    ClassPathResource res = new ClassPathResource(path);
                    if (res.exists()) {
                        ScriptUtils.executeSqlScript(conn, new EncodedResource(res, StandardCharsets.UTF_8));
                    }
                }
            } finally {
                try (var st = conn.createStatement()) {
                    st.execute("SELECT pg_advisory_unlock(7704502)");
                }
            }
            log.info("Audit schema initialized idempotently ({} scripts)", MIGRATIONS.size());
        }
    }
}
