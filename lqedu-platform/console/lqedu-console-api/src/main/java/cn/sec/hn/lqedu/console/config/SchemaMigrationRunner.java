package cn.sec.hn.lqedu.console.config;

import liquibase.Contexts;
import liquibase.LabelExpression;
import liquibase.Liquibase;
import liquibase.database.Database;
import liquibase.database.DatabaseFactory;
import liquibase.database.jvm.JdbcConnection;
import liquibase.resource.ClassLoaderResourceAccessor;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;
import org.springframework.beans.factory.InitializingBean;
import org.springframework.core.io.ClassPathResource;
import org.springframework.core.io.Resource;
import org.springframework.core.io.support.PathMatchingResourcePatternResolver;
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
import java.util.ArrayList;
import java.util.Comparator;
import java.util.HashSet;
import java.util.HexFormat;
import java.util.List;
import java.util.Set;

/**
 * 快速 Schema 迁移入口：变更日志指纹未变化时完全跳过 Liquibase，
 * 避免每次启动都付出约 4 秒的 Liquibase 类加载与 changelog 解析成本。
 */
@Component
public class SchemaMigrationRunner implements InitializingBean {

    private static final Logger log = LoggerFactory.getLogger(SchemaMigrationRunner.class);
    private static final String CHANGELOG = "db/changelog/db.changelog-master.yaml";
    private static final String HASH_KEY = "schema.changelog.sha";

    private final DataSource dataSource;
    private final PathMatchingResourcePatternResolver resources = new PathMatchingResourcePatternResolver();

    public SchemaMigrationRunner(DataSource dataSource) {
        this.dataSource = dataSource;
    }

    @Override
    public void afterPropertiesSet() {
        long started = System.currentTimeMillis();
        String fingerprint;
        try {
            fingerprint = fingerprint();
        } catch (Exception exception) {
            throw new IllegalStateException("无法计算数据库变更日志指纹", exception);
        }

        try (Connection connection = dataSource.getConnection()) {
            if (fingerprint.equals(readMarker(connection)) && hasAppliedChanges(connection)) {
                ensureServiceAuthColumns(connection);
                log.info("Schema changelog unchanged ({}); Liquibase skipped in {} ms",
                        fingerprint.substring(0, 12), System.currentTimeMillis() - started);
                return;
            }

            log.info("Schema changelog changed or first run; applying Liquibase changelog");
            Database database = DatabaseFactory.getInstance()
                    .findCorrectDatabaseImplementation(new JdbcConnection(connection));
            Liquibase liquibase = new Liquibase(CHANGELOG, new ClassLoaderResourceAccessor(), database);
            liquibase.update(new Contexts(), new LabelExpression());
            ensureServiceAuthColumns(connection);
            writeMarker(connection, fingerprint);
            database.close();
            log.info("Schema migration completed in {} ms", System.currentTimeMillis() - started);
        } catch (Exception exception) {
            throw new IllegalStateException("数据库 Schema 迁移失败", exception);
        }
    }

    private String fingerprint() throws Exception {
        MessageDigest digest = MessageDigest.getInstance("SHA-256");
        updateDigest(digest, new ClassPathResource(CHANGELOG));

        List<Resource> sqlFiles = new ArrayList<>(List.of(
                resources.getResources("classpath*:db/changelog/sql/*.sql")));
        sqlFiles.sort(Comparator.comparing(resource -> String.valueOf(resource.getFilename())));
        for (Resource resource : sqlFiles) {
            updateDigest(digest, resource);
        }
        return HexFormat.of().formatHex(digest.digest());
    }

    private void updateDigest(MessageDigest digest, Resource resource) throws IOException {
        digest.update(String.valueOf(resource.getFilename()).getBytes(StandardCharsets.UTF_8));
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

    private boolean hasAppliedChanges(Connection connection) {
        try (PreparedStatement statement = connection.prepareStatement(
                "SELECT COUNT(*) FROM DATABASECHANGELOG")) {
            try (ResultSet result = statement.executeQuery()) {
                return result.next() && result.getInt(1) > 0;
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