package cn.sec.hn.lqedu.iam;

import com.zaxxer.hikari.HikariConfig;
import com.zaxxer.hikari.HikariDataSource;
import jakarta.annotation.PreDestroy;
import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.stereotype.Component;

import javax.sql.DataSource;
import java.io.PrintWriter;
import java.sql.Connection;
import java.sql.SQLException;
import java.sql.SQLFeatureNotSupportedException;
import java.time.Instant;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Objects;
import java.util.concurrent.atomic.AtomicInteger;
import java.util.logging.Logger;

/**
 * IAM 登录/用户链路的运行期数据源。
 *
 * <p>未分配数据源时使用 IAM 启动配置的默认库；控制台下发主备后，登录与用户查询切到新主库。
 * 主库连接失败时在同一把锁内切到备库，避免两个节点同时被当成主库使用。这里只做连接级
 * failover，数据库复制本身仍由 PostgreSQL/KingbaseES 的复制能力负责。</p>
 */
@Component
public class IamUserDataSource implements DataSource {

    public record Target(String id, String role, String engine, String host, int port,
                         String database, String username, String password) {
    }

    private final DataSource defaultDataSource;
    private final Object switchLock = new Object();
    private final AtomicInteger switches = new AtomicInteger();

    private volatile DataSource primary;
    private volatile DataSource standby;
    private volatile DataSource active;
    private volatile Target primaryTarget;
    private volatile Target standbyTarget;
    private volatile String activeRole = "DEFAULT";
    private volatile Instant switchedAt;
    private volatile String lastError;

    public IamUserDataSource(@Qualifier("iamDefaultDataSource") DataSource defaultDataSource) {
        this.defaultDataSource = defaultDataSource;
        this.active = defaultDataSource;
    }

    public synchronized void configure(Target primaryTarget, Target standbyTarget) {
        Objects.requireNonNull(primaryTarget, "primaryTarget");
        DataSource nextPrimary = pool(primaryTarget);
        DataSource nextStandby = null;
        String standbyError = null;
        if (standbyTarget != null) {
            try {
                nextStandby = pool(standbyTarget);
            } catch (RuntimeException exception) {
                standbyError = rootMessage(exception);
            }
        }
        DataSource previousPrimary = primary;
        DataSource previousStandby = standby;
        install(nextPrimary, nextStandby, primaryTarget, standbyTarget);
        this.lastError = standbyError;
        closeQuietly(previousPrimary);
        closeQuietly(previousStandby);
    }

    /**
     * 测试与运行期配置共用的一次性安装点，不创建连接池、不关闭旧池。
     */
    void install(DataSource nextPrimary, DataSource nextStandby,
                 Target primaryTarget, Target standbyTarget) {
        synchronized (switchLock) {
            this.primary = nextPrimary;
            this.standby = nextStandby;
            this.primaryTarget = primaryTarget;
            this.standbyTarget = nextStandby == null ? null : standbyTarget;
            this.active = nextPrimary;
            this.activeRole = "PRIMARY";
            this.switchedAt = Instant.now();
            this.lastError = null;
        }
    }

    public synchronized void resetToDefault() {
        DataSource previousPrimary = primary;
        DataSource previousStandby = standby;
        synchronized (switchLock) {
            this.primary = null;
            this.standby = null;
            this.primaryTarget = null;
            this.standbyTarget = null;
            this.active = defaultDataSource;
            this.activeRole = "DEFAULT";
            this.switchedAt = Instant.now();
            this.lastError = null;
        }
        closeQuietly(previousPrimary);
        closeQuietly(previousStandby);
    }

    @Override
    public Connection getConnection() throws SQLException {
        DataSource current = active;
        try {
            return validated(current.getConnection());
        } catch (SQLException exception) {
            return failover(current, exception);
        }
    }

    @Override
    public Connection getConnection(String username, String password) throws SQLException {
        DataSource current = active;
        try {
            return validated(current.getConnection(username, password));
        } catch (SQLException exception) {
            return failover(current, exception);
        }
    }

    private Connection validated(Connection connection) throws SQLException {
        try {
            if (connection.isValid(1)) {
                return connection;
            }
            connection.close();
            throw new SQLException("数据源连接已失效");
        } catch (SQLException exception) {
            try {
                connection.close();
            } catch (SQLException ignored) {
                // keep the original failure
            }
            throw exception;
        }
    }

    private Connection failover(DataSource failed, SQLException original) throws SQLException {
        synchronized (switchLock) {
            if (failed == primary && standby != null) {
                try {
                    Connection connection = validated(standby.getConnection());
                    active = standby;
                    activeRole = "STANDBY";
                    switchedAt = Instant.now();
                    switches.incrementAndGet();
                    lastError = "主库连接失败，已切备：" + rootMessage(original);
                    return connection;
                } catch (SQLException standbyException) {
                    lastError = "主库失败且备库不可用：" + rootMessage(original)
                            + "；备库：" + rootMessage(standbyException);
                    original.addSuppressed(standbyException);
                    throw original;
                }
            }
            if (failed == standby && primary != null) {
                try {
                    Connection connection = validated(primary.getConnection());
                    active = primary;
                    activeRole = "PRIMARY";
                    switchedAt = Instant.now();
                    switches.incrementAndGet();
                    lastError = "备库连接失败，已尝试回主：" + rootMessage(original);
                    return connection;
                } catch (SQLException primaryException) {
                    lastError = "备库失败且主库不可用：" + rootMessage(original)
                            + "；主库：" + rootMessage(primaryException);
                    original.addSuppressed(primaryException);
                    throw original;
                }
            }
            lastError = rootMessage(original);
            throw original;
        }
    }

    public Map<String, Object> selfCheck() {
        long start = System.nanoTime();
        Map<String, Object> result = new LinkedHashMap<>();
        try (Connection connection = getConnection()) {
            long count;
            try (var statement = connection.createStatement();
                 var rs = statement.executeQuery("SELECT COUNT(*) FROM app_user")) {
                rs.next();
                count = rs.getLong(1);
            }
            result.put("ok", true);
            result.put("activeRole", activeRole);
            result.put("userCount", count);
            result.put("latencyMs", (System.nanoTime() - start) / 1_000_000);
            result.put("message", "用户数据源读写自检通过");
        } catch (Exception exception) {
            result.put("ok", false);
            result.put("activeRole", activeRole);
            result.put("latencyMs", (System.nanoTime() - start) / 1_000_000);
            result.put("message", rootMessage(exception));
        }
        result.put("status", status());
        return result;
    }

    public Map<String, Object> status() {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("configured", primary != null);
        result.put("activeRole", activeRole);
        result.put("switches", switches.get());
        result.put("switchedAt", switchedAt == null ? null : switchedAt.toString());
        result.put("lastError", lastError);
        result.put("primaryAvailable", reachable(primary));
        result.put("standbyAvailable", reachable(standby));
        result.put("primary", target(primaryTarget));
        result.put("standby", target(standbyTarget));
        return result;
    }

    public String activeRole() {
        return activeRole;
    }

    private Map<String, Object> target(Target target) {
        if (target == null) {
            return null;
        }
        Map<String, Object> value = new LinkedHashMap<>();
        value.put("id", target.id());
        value.put("role", target.role());
        value.put("engine", target.engine());
        value.put("host", target.host());
        value.put("port", target.port());
        value.put("database", target.database());
        return value;
    }

    private boolean reachable(DataSource dataSource) {
        if (dataSource == null) {
            return false;
        }
        try (Connection ignored = dataSource.getConnection()) {
            return true;
        } catch (Exception ignored) {
            return false;
        }
    }

    private HikariDataSource pool(Target target) {
        HikariConfig config = new HikariConfig();
        config.setJdbcUrl(jdbcUrl(target));
        config.setUsername(target.username());
        config.setPassword(target.password() == null ? "" : target.password());
        if (target.engine() != null && "KINGBASE".equalsIgnoreCase(target.engine())) {
            config.setDriverClassName("com.kingbase8.Driver");
        } else {
            config.setDriverClassName("org.postgresql.Driver");
        }
        config.setPoolName("iam-user-" + target.role().toLowerCase() + "-"
                + Integer.toUnsignedString(target.id().hashCode()));
        config.setMaximumPoolSize(6);
        config.setMinimumIdle(0);
        config.setConnectionTimeout(3_000);
        config.setValidationTimeout(1_000);
        config.setConnectionTestQuery("SELECT 1");
        // 启动恢复时主库可能暂时不可达；先建立连接池，首次取连接失败后再切备库。
        config.setInitializationFailTimeout(-1);
        return new HikariDataSource(config);
    }

    private String jdbcUrl(Target target) {
        String prefix = "KINGBASE".equalsIgnoreCase(target.engine())
                ? "jdbc:kingbase8://" : "jdbc:postgresql://";
        return prefix + target.host() + ":" + target.port() + "/" + target.database();
    }

    @PreDestroy
    public void close() {
        closeQuietly(primary);
        closeQuietly(standby);
    }

    private void closeQuietly(DataSource dataSource) {
        if (dataSource instanceof AutoCloseable closeable) {
            try {
                closeable.close();
            } catch (Exception ignored) {
                // Best-effort pool cleanup.
            }
        }
    }

    private String rootMessage(Throwable throwable) {
        Throwable current = throwable;
        while (current.getCause() != null && current.getCause() != current) {
            current = current.getCause();
        }
        String message = current.getMessage();
        return message == null ? current.getClass().getSimpleName() : message;
    }

    @Override
    public PrintWriter getLogWriter() throws SQLException {
        return active.getLogWriter();
    }

    @Override
    public void setLogWriter(PrintWriter out) throws SQLException {
        active.setLogWriter(out);
    }

    @Override
    public void setLoginTimeout(int seconds) throws SQLException {
        active.setLoginTimeout(seconds);
    }

    @Override
    public int getLoginTimeout() throws SQLException {
        return active.getLoginTimeout();
    }

    @Override
    public Logger getParentLogger() throws SQLFeatureNotSupportedException {
        return active.getParentLogger();
    }

    @Override
    public <T> T unwrap(Class<T> iface) throws SQLException {
        return active.unwrap(iface);
    }

    @Override
    public boolean isWrapperFor(Class<?> iface) throws SQLException {
        return active.isWrapperFor(iface);
    }
}