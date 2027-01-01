package cn.sec.hn.lqedu.academic;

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
 * 教务域 PostgreSQL 幂等 Schema 初始化器：
 * 在开启 lqedu.flyway.enabled=true 时自动执行 V2/V3/V4 教务建表脚本，不与 IAM 的 Flyway 历史表冲突。
 */
@Component
public class AcademicSchemaInitializer implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(AcademicSchemaInitializer.class);
    private static final List<String> MIGRATIONS = List.of(
            "db/migration/V2__academic_organization.sql",
            "db/migration/V3__academic_courses_and_schedule.sql",
            "db/migration/V4__academic_org_tenant.sql"
    );

    private final DataSource dataSource;
    private final boolean enabled;

    public AcademicSchemaInitializer(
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
                st.execute("SELECT pg_advisory_lock(7704501)");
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
                    st.execute("SELECT pg_advisory_unlock(7704501)");
                }
            }
            log.info("Academic schema initialized idempotently ({} scripts)", MIGRATIONS.size());
        }
    }
}
