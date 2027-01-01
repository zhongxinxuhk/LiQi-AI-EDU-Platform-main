package cn.sec.hn.lqedu.console.config;

import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.support.EncodedResource;
import org.springframework.jdbc.datasource.init.ScriptUtils;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.security.MessageDigest;
import java.sql.Connection;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Statement;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.Set;

/**
 * 极速幂等 Schema 初始化器：直接通过 JDBC 事务执行单文件 {@code 001-sys-init.sql}，
 * 并通过 SHA-256 指纹缓存实现二次启动毫秒级跳过；彻底免除 Liquibase 约 4 秒的类加载、
 * 解析开销与历史校验和冲突问题。
 */
@Component
public class SchemaMigrationRunner implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(SchemaMigrationRunner.class);
    private static final String INIT_SQL = "db/changelog/sql/001-sys-init.sql";
    private static final String HASH_KEY = "schema.changelog.sha";

    private final DataSource dataSource;

    public SchemaMigrationRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() {
        long started = System.currentTimeMillis();
        ClassPathResource script = new ClassPathResource(INIT_SQL);
        String fingerprint;
        try {
            fingerprint = fingerprint(script);
        } catch (Exception exception) {
            throw new IllegalStateException("无法计算数据库初始化脚本指纹", exception);
        }

        try (Connection connection = dataSource.getConnection()) {
            if (fingerprint.equals(readMarker(connection)) && hasCoreSchema(connection)) {
                ensureServiceAuthColumns(connection);
                log.info("Schema unchanged ({}); skipped in {} ms",
                        fingerprint.substring(0, 12), System.currentTimeMillis() - started);
                return;
            }

            boolean previousAutoCommit = connection.getAutoCommit();
            connection.setAutoCommit(false);
            try {
                ScriptUtils.executeSqlScript(connection, new EncodedResource(script, StandardCharsets.UTF_8));
                ensureServiceAuthColumns(connection);
                writeMarker(connection, fingerprint);
                connection.commit();
            } catch (Exception exception) {
                try {
                    connection.rollback();
                } catch (SQLException ignored) {
                }
                throw exception;
            } finally {
                connection.setAutoCommit(previousAutoCommit);
            }
            log.info("Schema initialized ({}) in {} ms",
                    fingerprint.substring(0, 12), System.currentTimeMillis() - started);
        } catch (Exception exception) {
            throw new IllegalStateException("数据库 Schema 初始化失败", exception);
        }
    }

    private String fingerprint(ClassPathResource resource) throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        updateDigest(digest, resource);
        return HexFormat.of().formatHex(digest.digest());
    }

    private void updateDigest(MessageDigest digest, ClassPathResource resource) throws IOException {
        digest.update(INIT_SQL.getBytes(StandardCharsets.UTF_8));
        digest.update(resource.getInputStream().readAllBytes());
    }

    private String readMarker(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT value FROM sys_setting WHERE key = ?")) {
            statement.setString(1, HASH_KEY);
            try (ResultSet result = statement.executeQuery()) {
                return result.next() ? result.getString(1) : null;
            }
        } catch (SQLException ignored) {
            return null;
        }
    }

    private boolean hasCoreSchema(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT 1 FROM sqlite_master WHERE type = 'table' AND name = 'sys_service'")) {
            try (ResultSet result = statement.executeQuery()) {
                return result.next();
            }
        } catch (SQLException ignored) {
            return false;
        }
    }

    private void ensureServiceAuthColumns(Connection connection) throws SQLException {
        Set<String> columns = new HashSet<>();
        try (PreparedStatement statement = connection.prepareStatement("PRAGMA table_info(sys_service)");
             ResultSet result = statement.executeQuery()) {
            while (result.next()) {
                columns.add(result.getString("name"));
            }
        }
        if (columns.isEmpty()) {
            return;
        }
        try (Statement ddl = connection.createStatement()) {
            if (!columns.contains("auth_type")) {
                ddl.execute("ALTER TABLE sys_service ADD COLUMN auth_type TEXT NOT NULL DEFAULT 'NONE'");
            }
            if (!columns.contains("auth_username")) {
                ddl.execute("ALTER TABLE sys_service ADD COLUMN auth_username TEXT");
            }
            if (!columns.contains("auth_secret_cipher")) {
                ddl.execute("ALTER TABLE sys_service ADD COLUMN auth_secret_cipher TEXT");
            }
            if (!columns.contains("auth_header")) {
                ddl.execute("ALTER TABLE sys_service ADD COLUMN auth_header TEXT");
            }
            if (!columns.contains("address_source")) {
                ddl.execute("ALTER TABLE sys_service ADD COLUMN address_source TEXT NOT NULL DEFAULT 'AUTO'");
            }
            if (!columns.contains("internal_endpoint")) {
                ddl.execute("ALTER TABLE sys_service ADD COLUMN internal_endpoint TEXT");
            }
        }
    }

    private void writeMarker(Connection connection, String fingerprint) throws SQLException {
        try (PreparedStatement statement = connection.prepareStatement("""
                INSERT INTO sys_setting(key, value, updated_at) VALUES (?, ?, datetime('now'))
                ON CONFLICT(key) DO UPDATE SET value = excluded.value, updated_at = excluded.updated_at
                """)) {
            statement.setString(1, HASH_KEY);
            statement.setString(2, fingerprint);
            statement.executeUpdate();
        }
    }
}
