package cn.sec.hn.lqedu.iam;

import org.springframework.beans.factory.InitializingBean;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Component;

/**
 * 飞书多应用表兜底初始化。
 *
 * <p>IAM 的 Flyway 默认关闭（由部署侧统一执行迁移）；这里使用 IF NOT EXISTS
 * 保证未开启 Flyway 的开发/单机环境也能直接使用多应用接入。正式迁移见
 * {@code V7__feishu_multi_app.sql}。
 */
@Component
public class FeishuAppSchemaInitializer implements InitializingBean {

    private final JdbcTemplate jdbcTemplate;

    public FeishuAppSchemaInitializer(JdbcTemplate jdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
    }

    @Override
    public void afterPropertiesSet() {
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_feishu_app (
                    id UUID PRIMARY KEY,
                    channel_id VARCHAR(160) UNIQUE,
                    organization VARCHAR(160) NOT NULL,
                    app_id VARCHAR(160) NOT NULL UNIQUE,
                    app_secret TEXT NOT NULL,
                    scopes TEXT,
                    redirect_uri TEXT,
                    enabled BOOLEAN NOT NULL DEFAULT TRUE,
                    created_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW(),
                    updated_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
        jdbcTemplate.execute("""
                CREATE INDEX IF NOT EXISTS ix_iam_feishu_app_enabled
                    ON iam_feishu_app(enabled)
                """);
        jdbcTemplate.execute("""
                CREATE TABLE IF NOT EXISTS iam_feishu_app_sync (
                    id SMALLINT PRIMARY KEY CHECK (id = 1),
                    synced_at TIMESTAMP WITH TIME ZONE NOT NULL DEFAULT NOW()
                )
                """);
    }
}
