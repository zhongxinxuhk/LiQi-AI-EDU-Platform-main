package cn.sec.hn.lqedu.console.web;

import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.console.audit.AuditService;
import cn.sec.hn.lqedu.console.security.CryptoSupport;
import cn.sec.hn.lqedu.console.security.SecretCodec;
import jakarta.servlet.http.HttpServletRequest;
import org.springframework.beans.factory.annotation.Value;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.ResponseStatus;
import org.springframework.web.bind.annotation.RestController;

import java.nio.file.Files;
import java.nio.file.Path;
import java.security.MessageDigest;
import java.time.Instant;
import java.time.ZoneOffset;
import java.time.format.DateTimeFormatter;
import java.util.HexFormat;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 系统底座运维管理：底座管理员账号/RBAC、SM4 密钥版本与轮换、SQLite 在线备份与完整性自检（TD §5.2.4 / §5.6 / UI-18）。
 */
@RestController
@RequestMapping("/api/v1/system")
public class SystemAdminController {

    public record CreateAdminRequest(String username, String password, List<String> roles, Boolean enabled) {
    }

    public record UpdateAdminRequest(List<String> roles, Boolean enabled) {
    }

    public record ResetPasswordRequest(String newPassword) {
    }

    public record BackupRequest(String note) {
    }

    private static final Set<String> ALLOWED_ROLES = Set.of(
            "ADMIN", "PLATFORM_ADMIN", "PLATFORM_OPERATOR", "PLATFORM_APPROVER", "PLATFORM_VIEWER");
    private static final DateTimeFormatter TS_FMT = DateTimeFormatter.ofPattern("yyyyMMdd'T'HHmmss'Z'")
            .withZone(ZoneOffset.UTC);

    private final JdbcTemplate jdbc;
    private final CryptoSupport crypto;
    private final SecretCodec secrets;
    private final AuditService audit;
    private final Path backupDir;

    public SystemAdminController(JdbcTemplate jdbc, CryptoSupport crypto, SecretCodec secrets,
                                 AuditService audit,
                                 @Value("${lqedu.console.backup-dir:./data/backup}") String backupDir) {
        this.jdbc = jdbc;
        this.crypto = crypto;
        this.secrets = secrets;
        this.audit = audit;
        this.backupDir = Path.of(backupDir);
    }

    // ==================== 底座管理员账号与角色 ====================

    @GetMapping("/admins")
    public List<Map<String, Object>> listAdmins() {
        List<Map<String, Object>> admins = jdbc.queryForList("""
                SELECT id, username, enabled, locked_until, failed_count, created_at, updated_at, version
                  FROM sys_admin
                 ORDER BY created_at ASC
                """);
        for (Map<String, Object> admin : admins) {
            List<String> roles = jdbc.queryForList(
                    "SELECT role FROM sys_admin_role WHERE admin_id = ? ORDER BY role",
                    String.class, admin.get("id"));
            admin.put("roles", roles);
        }
        return admins;
    }

    @PostMapping("/admins")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createAdmin(@RequestBody CreateAdminRequest request, HttpServletRequest http) {
        if (request == null || request.username() == null || request.username().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "用户名不能为空");
        }
        if (request.password() == null || request.password().length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "初始口令长度不能少于 6 位");
        }
        List<String> roles = normalizeRoles(request.roles());
        String username = request.username().strip();
        Integer exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM sys_admin WHERE username = ?", Integer.class, username);
        if (exists != null && exists > 0) {
            throw new ApiException(HttpStatus.CONFLICT, "底座管理员账号已存在：" + username);
        }

        String id = UUID.randomUUID().toString();
        jdbc.update("""
                INSERT INTO sys_admin(id, username, password_hash, enabled, failed_count,
                                      created_at, updated_at, version)
                VALUES (?, ?, ?, ?, 0, datetime('now'), datetime('now'), 0)
                """, id, username, crypto.hashPassword(request.password()),
                Boolean.FALSE.equals(request.enabled()) ? 0 : 1);
        for (String role : roles) {
            jdbc.update("INSERT INTO sys_admin_role(admin_id, role) VALUES (?, ?)", id, role);
        }
        Map<String, Object> created = getAdmin(id);
        audit.record(http, "SYSTEM_ADMIN_CREATE", "SYSTEM_ADMIN", id, null, created);
        return created;
    }

    @PutMapping("/admins/{id}")
    public Map<String, Object> updateAdmin(@PathVariable String id,
                                           @RequestBody UpdateAdminRequest request,
                                           HttpServletRequest http) {
        Map<String, Object> before = getAdmin(id);
        if (request.enabled() != null) {
            if (!request.enabled() && String.valueOf(before.get("username")).equalsIgnoreCase(actor(http))) {
                throw new ApiException(HttpStatus.CONFLICT, "不能停用当前正在登录的管理员账号");
            }
            jdbc.update("""
                    UPDATE sys_admin SET enabled = ?, updated_at = datetime('now'), version = version + 1
                     WHERE id = ?
                    """, request.enabled() ? 1 : 0, id);
        }
        if (request.roles() != null) {
            List<String> roles = normalizeRoles(request.roles());
            jdbc.update("DELETE FROM sys_admin_role WHERE admin_id = ?", id);
            for (String role : roles) {
                jdbc.update("INSERT INTO sys_admin_role(admin_id, role) VALUES (?, ?)", id, role);
            }
        }
        Map<String, Object> after = getAdmin(id);
        audit.record(http, "SYSTEM_ADMIN_UPDATE", "SYSTEM_ADMIN", id, before, after);
        return after;
    }

    @PostMapping("/admins/{id}/reset-password")
    public Map<String, Object> resetPassword(@PathVariable String id,
                                             @RequestBody ResetPasswordRequest request,
                                             HttpServletRequest http) {
        Map<String, Object> admin = getAdmin(id);
        if (request == null || request.newPassword() == null || request.newPassword().length() < 6) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "新口令长度不能少于 6 位");
        }
        jdbc.update("""
                UPDATE sys_admin
                   SET password_hash = ?, failed_count = 0, locked_until = NULL,
                       updated_at = datetime('now'), version = version + 1
                 WHERE id = ?
                """, crypto.hashPassword(request.newPassword()), id);
        audit.record(http, "SYSTEM_ADMIN_RESET_PASSWORD", "SYSTEM_ADMIN", id,
                Map.of("username", admin.get("username")), Map.of("reset", true));
        return Map.of("ok", true, "id", id, "username", admin.get("username"));
    }

    @PostMapping("/admins/{id}/unlock")
    public Map<String, Object> unlockAdmin(@PathVariable String id, HttpServletRequest http) {
        Map<String, Object> before = getAdmin(id);
        jdbc.update("""
                UPDATE sys_admin
                   SET failed_count = 0, locked_until = NULL, updated_at = datetime('now')
                 WHERE id = ?
                """, id);
        Map<String, Object> after = getAdmin(id);
        audit.record(http, "SYSTEM_ADMIN_UNLOCK", "SYSTEM_ADMIN", id, before, after);
        return after;
    }

    // ==================== 密钥状态与在线轮换 ====================

    @GetMapping("/secrets/status")
    public Map<String, Object> secretStatus() {
        return secrets.secretSummary();
    }

    @PostMapping("/secrets/rotate")
    public Map<String, Object> rotateSecret(HttpServletRequest http) {
        Map<String, Object> result = secrets.rotateKey();
        audit.record(http, "SYSTEM_SECRET_ROTATE", "SYSTEM_SECRET", "console.secret.key", null, result);
        return result;
    }

    // ==================== SQLite 在线备份（VACUUM INTO）与自检 ====================

    @GetMapping("/backups")
    public List<Map<String, Object>> listBackups() {
        return jdbc.queryForList("""
                SELECT id, file_name, file_path, size_bytes, sha256, integrity_check, state, note,
                       created_by, created_at
                  FROM sys_backup_record
                 ORDER BY created_at DESC
                 LIMIT 50
                """);
    }

    @PostMapping("/backups")
    @ResponseStatus(HttpStatus.CREATED)
    public Map<String, Object> createBackup(@RequestBody(required = false) BackupRequest request,
                                            HttpServletRequest http) {
        String id = UUID.randomUUID().toString();
        String fileName = "sys-" + TS_FMT.format(Instant.now()) + "-" + id.substring(0, 6) + ".db";
        String note = (request == null || request.note() == null || request.note().isBlank())
                ? "手动在线备份（VACUUM INTO）"
                : request.note().strip();
        try {
            Files.createDirectories(backupDir);
            Path target = backupDir.resolve(fileName).toAbsolutePath().normalize();
            String escapedPath = target.toString().replace("'", "''");
            jdbc.execute("VACUUM INTO '" + escapedPath + "'");

            long size = Files.size(target);
            String sha256 = sha256(target);
            String integrity = runIntegrityCheck();

            jdbc.update("""
                    INSERT INTO sys_backup_record(id, file_name, file_path, size_bytes, sha256,
                                                  integrity_check, state, note, created_by, created_at)
                    VALUES (?, ?, ?, ?, ?, ?, 'SUCCEEDED', ?, ?, datetime('now'))
                    """, id, fileName, target.toString(), size, sha256, integrity, note, actor(http));
            Map<String, Object> record = jdbc.queryForMap("SELECT * FROM sys_backup_record WHERE id = ?", id);
            audit.record(http, "SYSTEM_BACKUP_CREATE", "SYSTEM_BACKUP", id, null, record);
            return record;
        } catch (Exception e) {
            throw new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "SQLite 在线备份失败：" + e.getMessage());
        }
    }

    @PostMapping("/backups/integrity-check")
    public Map<String, Object> integrityCheck() {
        String result = runIntegrityCheck();
        return Map.of("ok", "ok".equalsIgnoreCase(result), "result", result,
                "checkedAt", Instant.now().toString());
    }

    private String runIntegrityCheck() {
        List<String> rows = jdbc.queryForList("PRAGMA integrity_check", String.class);
        return rows.isEmpty() ? "unknown" : String.join("; ", rows);
    }

    private String sha256(Path file) throws Exception {
        MessageDigest md = MessageDigest.getInstance("SHA-256");
        md.update(Files.readAllBytes(file));
        return HexFormat.of().formatHex(md.digest());
    }

    private Map<String, Object> getAdmin(String id) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT id, username, enabled, locked_until, failed_count, created_at, updated_at, version
                  FROM sys_admin WHERE id = ?
                """, id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "底座管理员不存在");
        }
        Map<String, Object> admin = new LinkedHashMap<>(rows.get(0));
        admin.put("roles", jdbc.queryForList(
                "SELECT role FROM sys_admin_role WHERE admin_id = ? ORDER BY role", String.class, id));
        return admin;
    }

    private List<String> normalizeRoles(List<String> roles) {
        if (roles == null || roles.isEmpty()) {
            return List.of("PLATFORM_VIEWER");
        }
        List<String> normalized = roles.stream()
                .filter(r -> r != null && !r.isBlank())
                .map(r -> r.trim().toUpperCase(Locale.ROOT))
                .distinct()
                .toList();
        for (String role : normalized) {
            if (!ALLOWED_ROLES.contains(role)) {
                throw new ApiException(HttpStatus.BAD_REQUEST, "不支持的底座角色：" + role);
            }
        }
        return normalized.isEmpty() ? List.of("PLATFORM_VIEWER") : normalized;
    }

    private String actor(HttpServletRequest request) {
        Object actor = request == null ? null : request.getAttribute("lqedu.actor");
        return actor == null || String.valueOf(actor).isBlank() ? "console" : String.valueOf(actor);
    }
}
