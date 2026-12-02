package cn.sec.hn.lqedu.iam;

import org.springframework.stereotype.Service;

import java.sql.Connection;
import java.sql.DriverManager;
import java.sql.PreparedStatement;
import java.sql.ResultSet;
import java.sql.Statement;
import java.time.Instant;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Properties;

/**
 * 接收底座控制台下发的 IAM 数据源分配，在目标库创建 schema/表并做一次真实读写自检。
 *
 * <p>主备两库都会被建表并自检；复制与自动切换依赖数据库层能力，这里不做伪造。</p>
 */
@Service
public class IamDatasourceProvisioner {

    public record Assignment(String serviceCode, String schemaName, List<Node> datasources,
                             List<Node> migrationSources) {
    }

    public record Node(String id, String role, String engine, String host, Integer port,
                       String databaseName, String username, String password, String schemaName) {
    }

    private static final List<String> ENGINES = List.of("POSTGRESQL", "KINGBASE");
    private static final List<String> ROLES = List.of("PRIMARY", "STANDBY");

    public Map<String, Object> provision(Assignment assignment) {
        if (assignment == null || assignment.serviceCode() == null
                || !assignment.serviceCode().matches("[a-z0-9][a-z0-9_-]{0,63}")) {
            throw new IllegalArgumentException("服务编码不合法");
        }
        if (assignment.datasources() == null || assignment.datasources().isEmpty()
                || assignment.datasources().size() > 2) {
            throw new IllegalArgumentException("数据源数量必须为 1 到 2 个");
        }
        String schema = schema(assignment.schemaName(), assignment.serviceCode());
        List<Map<String, Object>> results = new ArrayList<>();
        List<String> roles = new ArrayList<>();
        for (Node node : assignment.datasources()) {
            if (node == null || node.id() == null || node.id().isBlank()) {
                throw new IllegalArgumentException("数据源 ID 不能为空");
            }
            String role = node.role() == null ? "" : node.role().toUpperCase(Locale.ROOT);
            if (!ROLES.contains(role) || roles.contains(role)) {
                throw new IllegalArgumentException("主备角色不合法或重复");
            }
            roles.add(role);
            String engine = node.engine() == null ? "" : node.engine().toUpperCase(Locale.ROOT);
            if (!ENGINES.contains(engine)) {
                throw new IllegalArgumentException("只支持 PostgreSQL 或 KingbaseES");
            }
            results.add(provisionNode(assignment.serviceCode(), schema, role, engine, node));
        }
        boolean ok = results.stream().allMatch(item -> Boolean.TRUE.equals(item.get("ok")));
        Map<String, Object> migration = migrate(assignment, schema, results);
        boolean migrationOk = Boolean.TRUE.equals(migration.get("ok"));
        Map<String, Object> response = new LinkedHashMap<>();
        response.put("ok", ok && migrationOk);
        response.put("serviceCode", assignment.serviceCode());
        response.put("schemaName", schema);
        response.put("message", !ok
                ? "部分数据源建表或自检失败"
                : (migrationOk ? "主备数据源建表、自检与旧主库数据迁移完成；复制与自动切换由数据库层负责"
                : "数据源建表完成，但旧主库数据迁移失败"));
        response.put("nodes", results);
        response.put("migration", migration);
        return response;
    }

    private Map<String, Object> migrate(Assignment assignment, String schema,
                                        List<Map<String, Object>> nodes) {
        Map<String, Object> result = new LinkedHashMap<>();
        List<Node> sources = assignment.migrationSources();
        if (sources == null || sources.isEmpty()) {
            result.put("ok", true);
            result.put("message", "没有旧数据源需要迁移");
            return result;
        }
        Node target = null;
        for (Map<String, Object> node : nodes) {
            if ("PRIMARY".equals(node.get("role")) && Boolean.TRUE.equals(node.get("ok"))) {
                target = assignment.datasources().stream()
                        .filter(item -> item.id().equals(node.get("id")))
                        .findFirst().orElse(null);
                break;
            }
        }
        if (target == null) {
            result.put("ok", false);
            result.put("message", "没有可用的新主库，无法迁移旧数据");
            return result;
        }
        Node finalTarget = target;
        Node source = sources.stream()
                .filter(item -> !item.id().equals(finalTarget.id()))
                .findFirst().orElse(null);
        if (source == null) {
            result.put("ok", true);
            result.put("message", "新主库与旧主库相同，无需迁移");
            return result;
        }
        String sourceSchema = schema(source.schemaName(), assignment.serviceCode());
        long started = System.nanoTime();
        try (Connection from = connect(sourceEngine(source.engine()), source);
             Connection to = connect(targetEngine(target.engine()), target)) {
            try (Statement statement = from.createStatement()) {
                statement.execute("SET search_path TO " + quote(sourceSchema));
            }
            try (Statement statement = to.createStatement()) {
                statement.execute("SET search_path TO " + quote(schema));
            }
            Map<String, Integer> copied = new LinkedHashMap<>();
            copied.put("users", copyUsers(from, to));
            copied.put("profiles", copyProfiles(from, to));
            copied.put("roles", copyRoles(from, to));
            copied.put("externalIdentities", copyExternalIdentities(from, to));
            copied.put("feishuIdentities", copyFeishuIdentities(from, to));
            long latency = (System.nanoTime() - started) / 1_000_000;
            result.put("ok", true);
            result.put("message", "旧主库数据迁移完成 · " + latency + "ms");
            result.put("copied", copied);
            result.put("latencyMs", latency);
        } catch (Exception exception) {
            String message = exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage();
            result.put("ok", false);
            result.put("message", message.length() > 400 ? message.substring(0, 400) : message);
        }
        return result;
    }

    private String sourceEngine(String engine) {
        return engine == null ? "POSTGRESQL" : engine.toUpperCase(Locale.ROOT);
    }

    private String targetEngine(String engine) {
        return sourceEngine(engine);
    }

    private Connection connect(String engine, Node node) throws Exception {
        String url = jdbcUrl(engine, node);
        Properties properties = new Properties();
        properties.setProperty("user", require(node.username(), "用户名"));
        properties.setProperty("password", node.password() == null ? "" : node.password());
        DriverManager.setLoginTimeout(8);
        return DriverManager.getConnection(url, properties);
    }

    private int copyUsers(Connection from, Connection to) throws Exception {
        String select = "SELECT id, username, password_hash, password_salt, password_algo, "
                + "password_subject, display_name_zh, display_name_en, avatar_url, mobile, email, "
                + "department_info, status, created_at, updated_at FROM app_user";
        String insert = "INSERT INTO app_user(id, username, password_hash, password_salt, "
                + "password_algo, password_subject, display_name_zh, display_name_en, avatar_url, "
                + "mobile, email, department_info, status, created_at, updated_at) "
                + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (id) DO NOTHING";
        int count = 0;
        try (Statement query = from.createStatement();
             ResultSet rs = query.executeQuery(select);
             PreparedStatement write = to.prepareStatement(insert)) {
            while (rs.next()) {
                for (int i = 1; i <= 15; i++) {
                    write.setObject(i, rs.getObject(i));
                }
                count += write.executeUpdate();
            }
        }
        return count;
    }

    private int copyProfiles(Connection from, Connection to) throws Exception {
        int count = 0;
        try (Statement query = from.createStatement();
             ResultSet rs = query.executeQuery("SELECT user_id, identity_number, school_name, "+
                     "college_name, major_name, active_identity_id, created_at, updated_at "+
                     "FROM app_user_profile");
             PreparedStatement write = to.prepareStatement("INSERT INTO app_user_profile(user_id, "+
                     "identity_number, school_name, college_name, major_name, active_identity_id, "+
                     "created_at, updated_at) VALUES (?, ?, ?, ?, ?, ?, ?, ?) "+
                     "ON CONFLICT (user_id) DO NOTHING")) {
            while (rs.next()) {
                for (int i = 1; i <= 8; i++) {
                    write.setObject(i, rs.getObject(i));
                }
                count += write.executeUpdate();
            }
        }
        return count;
    }

    private int copyRoles(Connection from, Connection to) throws Exception {
        int count = 0;
        try (Statement query = from.createStatement();
             ResultSet rs = query.executeQuery(
                     "SELECT user_id, role, created_at FROM app_user_role");
             PreparedStatement write = to.prepareStatement(
                     "INSERT INTO app_user_role(user_id, role, created_at) VALUES (?, ?, ?) "
                             + "ON CONFLICT (user_id, role) DO NOTHING")) {
            while (rs.next()) {
                for (int i = 1; i <= 3; i++) {
                    write.setObject(i, rs.getObject(i));
                }
                count += write.executeUpdate();
            }
        }
        return count;
    }

    private int copyExternalIdentities(Connection from, Connection to) throws Exception {
        int count = 0;
        try (Statement query = from.createStatement();
             ResultSet rs = query.executeQuery("SELECT id, user_id, provider, external_subject_id, "
                     + "provider_user_id, open_id, union_id, tenant_key, employee_no, display_label, "
                     + "status, created_at, updated_at FROM external_identity");
             PreparedStatement write = to.prepareStatement("INSERT INTO external_identity(id, user_id, "
                     + "provider, external_subject_id, provider_user_id, open_id, union_id, tenant_key, "
                     + "employee_no, display_label, status, created_at, updated_at) "
                     + "VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?) "
                     + "ON CONFLICT (provider, external_subject_id) DO NOTHING")) {
            while (rs.next()) {
                for (int i = 1; i <= 13; i++) {
                    write.setObject(i, rs.getObject(i));
                }
                count += write.executeUpdate();
            }
        }
        return count;
    }

    private int copyFeishuIdentities(Connection from, Connection to) throws Exception {
        int count = 0;
        try (Statement query = from.createStatement();
             ResultSet rs = query.executeQuery("SELECT user_id, open_id, union_id, feishu_user_id, "
                     + "tenant_key, employee_no, created_at, updated_at FROM feishu_identity");
             PreparedStatement write = to.prepareStatement("INSERT INTO feishu_identity(user_id, open_id, "
                     + "union_id, feishu_user_id, tenant_key, employee_no, created_at, updated_at) "
                     + "VALUES (?, ?, ?, ?, ?, ?, ?, ?) ON CONFLICT (user_id) DO NOTHING")) {
            while (rs.next()) {
                for (int i = 1; i <= 8; i++) {
                    write.setObject(i, rs.getObject(i));
                }
                count += write.executeUpdate();
            }
        }
        return count;
    }

    private Map<String, Object> provisionNode(String serviceCode, String schema, String role,
                                              String engine, Node node) {
        Map<String, Object> result = new LinkedHashMap<>();
        result.put("id", node.id());
        result.put("role", role);
        result.put("engine", engine);
        long start = System.nanoTime();
        try {
            String url = jdbcUrl(engine, node);
            Properties properties = new Properties();
            properties.setProperty("user", require(node.username(), "用户名"));
            properties.setProperty("password", node.password() == null ? "" : node.password());
            DriverManager.setLoginTimeout(8);
            try (Connection connection = DriverManager.getConnection(url, properties)) {
                connection.setAutoCommit(true);
                try (Statement statement = connection.createStatement()) {
                    statement.setQueryTimeout(8);
                    statement.execute("CREATE SCHEMA IF NOT EXISTS " + quote(schema));
                    statement.execute("SET search_path TO " + quote(schema));
                    for (String ddl : DDL) {
                        statement.execute(ddl);
                    }
                    try (PreparedStatement probe = connection.prepareStatement("""
                            INSERT INTO iam_provision_state(id, service_code, role, provisioned_at)
                            VALUES (?, ?, ?, ?)
                            ON CONFLICT (id) DO UPDATE
                              SET service_code = EXCLUDED.service_code,
                                  role = EXCLUDED.role,
                                  provisioned_at = EXCLUDED.provisioned_at
                            """)) {
                        probe.setString(1, "service:" + serviceCode);
                        probe.setString(2, serviceCode);
                        probe.setString(3, role);
                        probe.setTimestamp(4, java.sql.Timestamp.from(Instant.now()));
                        probe.executeUpdate();
                    }
                    try (Statement check = connection.createStatement();
                         ResultSet rs = check.executeQuery("SELECT COUNT(*) FROM app_user")) {
                        if (!rs.next()) {
                            throw new IllegalStateException("自检查询未返回结果");
                        }
                    }
                }
                long latency = (System.nanoTime() - start) / 1_000_000;
                result.put("ok", true);
                result.put("message", "建表与读写自检通过 · " + latency + "ms");
                result.put("latencyMs", latency);
                result.put("database", connection.getMetaData().getDatabaseProductName());
            }
        } catch (Exception exception) {
            long latency = (System.nanoTime() - start) / 1_000_000;
            String message = exception.getMessage() == null
                    ? exception.getClass().getSimpleName() : exception.getMessage();
            if (message.length() > 400) {
                message = message.substring(0, 400);
            }
            result.put("ok", false);
            result.put("message", message);
            result.put("latencyMs", latency);
        }
        return result;
    }

    private String jdbcUrl(String engine, Node node) {
        String host = require(node.host(), "主机");
        String database = require(node.databaseName(), "库名");
        int port = node.port() == null || node.port() <= 0
                ? ("KINGBASE".equals(engine) ? 54321 : 5432) : node.port();
        return ("KINGBASE".equals(engine) ? "jdbc:kingbase8://" : "jdbc:postgresql://")
                + host + ":" + port + "/" + database;
    }

    private String schema(String requested, String serviceCode) {
        String value = requested == null || requested.isBlank()
                ? "lqedu_" + serviceCode.replaceAll("[^a-zA-Z0-9_]", "_") : requested;
        if (!value.matches("[a-zA-Z_][a-zA-Z0-9_]{0,62}")) {
            throw new IllegalArgumentException("schema 名称不合法");
        }
        return value;
    }

    private String quote(String identifier) {
        return "\"" + identifier.replace("\"", "\"\"") + "\"";
    }

    private String require(String value, String label) {
        if (value == null || value.isBlank()) {
            throw new IllegalArgumentException(label + "不能为空");
        }
        return value;
    }

    private static final List<String> DDL = List.of(
            """
            CREATE TABLE IF NOT EXISTS app_user (
                id UUID PRIMARY KEY,
                username VARCHAR(120) NOT NULL UNIQUE,
                password_hash VARCHAR(255),
                password_salt VARCHAR(128),
                password_algo VARCHAR(64),
                password_subject VARCHAR(160),
                display_name_zh VARCHAR(120),
                display_name_en VARCHAR(120),
                avatar_url TEXT,
                mobile VARCHAR(64),
                email VARCHAR(180),
                department_info TEXT,
                status VARCHAR(32) NOT NULL DEFAULT 'ACTIVE',
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS app_user_profile (
                user_id UUID PRIMARY KEY REFERENCES app_user(id) ON DELETE CASCADE,
                identity_number VARCHAR(120),
                school_name TEXT,
                college_name TEXT,
                major_name TEXT,
                active_identity_id VARCHAR(120) NOT NULL DEFAULT 'profile',
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS app_user_role (
                user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
                role VARCHAR(32) NOT NULL,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                PRIMARY KEY (user_id, role)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS external_identity (
                id UUID PRIMARY KEY,
                user_id UUID NOT NULL REFERENCES app_user(id) ON DELETE CASCADE,
                provider VARCHAR(64) NOT NULL,
                external_subject_id VARCHAR(200) NOT NULL,
                provider_user_id VARCHAR(200),
                open_id VARCHAR(200),
                union_id VARCHAR(200),
                tenant_key VARCHAR(160),
                employee_no VARCHAR(120),
                display_label VARCHAR(200),
                raw_profile JSONB,
                status VARCHAR(32) NOT NULL DEFAULT 'BOUND',
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                UNIQUE (provider, external_subject_id)
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS feishu_identity (
                user_id UUID NOT NULL UNIQUE REFERENCES app_user(id) ON DELETE CASCADE,
                open_id VARCHAR(160) UNIQUE,
                union_id VARCHAR(160),
                feishu_user_id VARCHAR(160),
                tenant_key VARCHAR(160),
                employee_no VARCHAR(120),
                raw_profile JSONB,
                created_at TIMESTAMPTZ NOT NULL DEFAULT NOW(),
                updated_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """,
            """
            CREATE TABLE IF NOT EXISTS iam_provision_state (
                id TEXT PRIMARY KEY,
                service_code VARCHAR(64) NOT NULL,
                role VARCHAR(16) NOT NULL,
                provisioned_at TIMESTAMPTZ NOT NULL DEFAULT NOW()
            )
            """
    );
}