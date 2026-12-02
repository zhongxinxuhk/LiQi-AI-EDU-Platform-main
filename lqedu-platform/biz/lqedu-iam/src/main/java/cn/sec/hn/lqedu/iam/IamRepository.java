package cn.sec.hn.lqedu.iam;

import cn.sec.hn.lqedu.common.dto.AuthRole;

import org.springframework.beans.factory.annotation.Qualifier;
import org.springframework.dao.DataAccessException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;
import org.springframework.transaction.annotation.Transactional;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.time.LocalDate;
import java.time.OffsetDateTime;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class IamRepository {
    private final JdbcTemplate jdbcTemplate;
    private final JdbcTemplate userJdbcTemplate;

    public IamRepository(
            JdbcTemplate jdbcTemplate,
            @Qualifier("iamUserJdbcTemplate") JdbcTemplate userJdbcTemplate) {
        this.jdbcTemplate = jdbcTemplate;
        this.userJdbcTemplate = userJdbcTemplate;
    }

    public Optional<UserRecord> findUserByUsername(String username) {
        return queryUser("""
                SELECT id, username, password_hash, password_salt, password_algo, password_subject,
                       display_name_zh, display_name_en, avatar_url, mobile, email,
                       department_info, status
                  FROM app_user
                 WHERE lower(username) = lower(?)
                """, username);
    }

    public Optional<UserRecord> findUserByEmail(String email) {
        return queryUser("""
                SELECT id, username, password_hash, password_salt, password_algo, password_subject,
                       display_name_zh, display_name_en, avatar_url, mobile, email,
                       department_info, status
                  FROM app_user
                 WHERE lower(email) = lower(?)
                 LIMIT 1
                """, email);
    }

    public Optional<UserRecord> findUserByFeishuOpenId(String openId) {
        return queryUser("""
                SELECT u.id, u.username, u.password_hash, u.password_salt, u.password_algo, u.password_subject,
                       u.display_name_zh, u.display_name_en, u.avatar_url, u.mobile, u.email,
                       u.department_info, u.status
                  FROM app_user u
                  JOIN feishu_identity f ON f.user_id = u.id
                 WHERE f.open_id = ?
                """, openId);
    }

    public Optional<UserRecord> findUserByExternalIdentity(
            String provider,
            String externalSubjectId,
            String providerUserId,
            String openId,
            String unionId
    ) {
        return queryUser("""
                SELECT u.id, u.username, u.password_hash, u.password_salt, u.password_algo, u.password_subject,
                       u.display_name_zh, u.display_name_en, u.avatar_url, u.mobile, u.email,
                       u.department_info, u.status
                  FROM app_user u
                 JOIN external_identity e ON e.user_id = u.id
                 WHERE e.provider = ?
                   AND (
                       (? IS NOT NULL AND e.external_subject_id = ?)
                    OR (? IS NOT NULL AND e.provider_user_id = ?)
                    OR (? IS NOT NULL AND e.open_id = ?)
                    OR (? IS NOT NULL AND e.union_id = ?)
                   )
                 ORDER BY CASE
                     WHEN e.status = 'BOUND' THEN 0
                      WHEN ? IS NOT NULL AND e.external_subject_id = ? THEN 1
                      WHEN ? IS NOT NULL AND e.provider_user_id = ? THEN 2
                      WHEN ? IS NOT NULL AND e.open_id = ? THEN 3
                      ELSE 4
                 END
                 LIMIT 1
                """, provider,
                externalSubjectId, externalSubjectId,
                providerUserId, providerUserId,
                openId, openId,
                unionId, unionId,
                externalSubjectId, externalSubjectId,
                providerUserId, providerUserId,
                openId, openId);
    }

    public Optional<UserRecord> findUserByExternalIdentity(UUID organizationId, UUID idpId, String externalSubjectId) {
        return queryUser("""
                SELECT u.id, u.username, u.password_hash, u.password_salt, u.password_algo, u.password_subject,
                       u.display_name_zh, u.display_name_en, u.avatar_url, u.mobile, u.email,
                       u.department_info, u.status
                  FROM app_user u
                  JOIN external_identity e ON e.user_id = u.id
                 WHERE e.organization_id = ?
                   AND e.idp_id = ?
                   AND e.external_subject_id = ?
                 LIMIT 1
                """, organizationId, idpId, externalSubjectId);
    }

    public UserRecord createUser(
            String username,
            String passwordHash,
            String passwordSalt,
            String passwordAlgo,
            String displayNameZh,
            String displayNameEn,
            String avatarUrl,
            String mobile,
            String email,
            String departmentInfo
    ) {
        UUID id = UUID.randomUUID();
        userJdbcTemplate.update("""
                INSERT INTO app_user (
                    id, username, password_hash, password_salt, password_algo, password_subject,
                    display_name_zh, display_name_en, avatar_url, mobile, email, department_info
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """, id, username, passwordHash, passwordSalt, passwordAlgo, null, displayNameZh, displayNameEn,
                avatarUrl, mobile, email, departmentInfo);
        return new UserRecord(id, username, passwordHash, passwordSalt, passwordAlgo, null, displayNameZh, displayNameEn,
                avatarUrl, mobile, email, departmentInfo, "ACTIVE");
    }

    public UserRecord updateUserProfile(
            UUID id,
            String displayNameZh,
            String displayNameEn,
            String avatarUrl,
            String mobile,
            String email,
            String departmentInfo
    ) {
        userJdbcTemplate.update("""
                UPDATE app_user
                   SET display_name_zh = ?,
                       display_name_en = ?,
                       avatar_url = ?,
                       mobile = ?,
                       email = ?,
                       department_info = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, displayNameZh, displayNameEn, avatarUrl, mobile, email, departmentInfo, id);
        return findUserById(id).orElseThrow();
    }

    public Optional<UserRecord> updateUserAccount(
            UUID id,
            String username,
            String displayNameZh,
            String displayNameEn,
            String avatarUrl,
            String mobile,
            String email,
            String departmentInfo
    ) {
        int updated = userJdbcTemplate.update("""
                UPDATE app_user
                   SET username = ?,
                       display_name_zh = ?,
                       display_name_en = ?,
                       avatar_url = ?,
                       mobile = ?,
                       email = ?,
                       department_info = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, username, displayNameZh, displayNameEn, avatarUrl, mobile, email, departmentInfo, id);
        return updated > 0 ? findUserById(id) : Optional.empty();
    }

    public Optional<UserRecord> findUserById(UUID id) {
        return queryUser("""
                SELECT id, username, password_hash, password_salt, password_algo, password_subject,
                       display_name_zh, display_name_en, avatar_url, mobile, email,
                       department_info, status
                  FROM app_user
                 WHERE id = ?
                """, id);
    }

    public List<UserRecord> listUsers(
            String query,
            String queryType,
            AuthRole role,
            String status,
            String unit,
            String collegeName,
            String majorName,
            int limit,
            int offset
    ) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildUserFilterWhere(query, queryType, role, status, unit, collegeName, majorName, args);
        args.add(limit);
        args.add(offset);
        return userJdbcTemplate.query("""
                SELECT id, username, password_hash, password_salt, password_algo, password_subject,
                       display_name_zh, display_name_en, avatar_url, mobile, email,
                       department_info, status
                  FROM app_user u
                  LEFT JOIN app_user_profile p ON p.user_id = u.id
                """ + where + """
                 ORDER BY u.created_at DESC
                 LIMIT ? OFFSET ?
                """, this::mapUser, args.toArray());
    }

    public long countUsers(
            String query,
            String queryType,
            AuthRole role,
            String status,
            String unit,
            String collegeName,
            String majorName
    ) {
        ArrayList<Object> args = new ArrayList<>();
        String where = buildUserFilterWhere(query, queryType, role, status, unit, collegeName, majorName, args);
        Long total = userJdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM app_user u
                  LEFT JOIN app_user_profile p ON p.user_id = u.id
                """ + where, Long.class, args.toArray());
        return total == null ? 0 : total;
    }

    public Optional<UserRecord> updateUserStatus(UUID id, String status) {
        userJdbcTemplate.update("""
                UPDATE app_user
                   SET status = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, status, id);
        return findUserById(id);
    }

    public void ensureRole(UUID userId, AuthRole role) {
        userJdbcTemplate.update("""
                INSERT INTO app_user_role (user_id, role)
                VALUES (?, ?)
                ON CONFLICT (user_id, role) DO NOTHING
                """, userId, role.name());
    }

    public void ensureUserOrg(UUID userId, UUID organizationId, String memberNo) {
        userJdbcTemplate.update("""
                INSERT INTO iam_user_org(user_id, organization_id, member_no, status)
                VALUES (?, ?, ?, 'ACTIVE')
                ON CONFLICT (user_id, organization_id) DO UPDATE
                   SET member_no = COALESCE(EXCLUDED.member_no, iam_user_org.member_no),
                       status = 'ACTIVE',
                       updated_at = NOW()
                """, userId, organizationId, memberNo);
    }

    public void ensureUserOrgRole(UUID userId, UUID organizationId, AuthRole role) {
        if (role == null) {
            return;
        }
        userJdbcTemplate.update("""
                INSERT INTO iam_user_org_role(user_id, organization_id, role)
                VALUES (?, ?, ?)
                ON CONFLICT (user_id, organization_id, role) DO NOTHING
                """, userId, organizationId, role.name());
    }

    public void replaceRoles(UUID userId, List<AuthRole> roles) {
        userJdbcTemplate.update("DELETE FROM app_user_role WHERE user_id = ?", userId);
        for (AuthRole role : roles) {
            ensureRole(userId, role);
        }
    }

    public long countAdmins() {
        Long total = userJdbcTemplate.queryForObject("""
                SELECT COUNT(DISTINCT user_id)
                  FROM app_user_role
                 WHERE role = 'admin'
                """, Long.class);
        return total == null ? 0 : total;
    }

    public void updatePassword(UUID userId, String passwordHash, String passwordSalt, String passwordAlgo, String passwordSubject) {
        userJdbcTemplate.update("""
                UPDATE app_user
                   SET password_hash = ?,
                       password_salt = ?,
                       password_algo = ?,
                       password_subject = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, passwordHash, passwordSalt, passwordAlgo, passwordSubject, userId);
    }

    public void deleteUser(UUID userId) {
        userJdbcTemplate.update("DELETE FROM app_user WHERE id = ?", userId);
    }

    public List<AuthRole> findRoles(UUID userId) {
        return userJdbcTemplate.query("""
                SELECT role
                  FROM app_user_role
                 WHERE user_id = ?
                 ORDER BY CASE role WHEN 'student' THEN 1 WHEN 'teacher' THEN 2 WHEN 'admin' THEN 3 ELSE 9 END
                """, (rs, rowNum) -> AuthRole.valueOf(rs.getString("role")), userId);
    }

    public List<ExternalIdentityRecord> findExternalIdentities(UUID userId) {
        return userJdbcTemplate.query("""
                SELECT id, user_id, provider, external_subject_id, provider_user_id,
                       open_id, union_id, tenant_key, employee_no, display_label, status
                  FROM external_identity
                 WHERE user_id = ?
                 ORDER BY provider, created_at
                """, this::mapExternalIdentity, userId);
    }

    public Optional<UserProfileRecord> findUserProfile(UUID userId) {
        try {
            return Optional.ofNullable(userJdbcTemplate.queryForObject("""
                    SELECT user_id, identity_number, school_name, college_name, major_name, active_identity_id
                      FROM app_user_profile
                     WHERE user_id = ?
                    """, this::mapUserProfile, userId));
        } catch (DataAccessException ignored) {
            return Optional.empty();
        }
    }

    public List<ExternalIdentityProfileRecord> findExternalIdentityProfiles(UUID userId) {
        try {
            return userJdbcTemplate.query("""
                    SELECT p.identity_id, p.identity_number, p.school_name, p.college_name, p.major_name
                      FROM external_identity_profile p
                      JOIN external_identity e ON e.id = p.identity_id
                     WHERE e.user_id = ?
                    """, this::mapExternalIdentityProfile, userId);
        } catch (DataAccessException ignored) {
            return List.of();
        }
    }

    public void upsertUserProfile(
            UUID userId,
            String identityNumber,
            String schoolName,
            String collegeName,
            String majorName,
            String activeIdentityId
    ) {
        userJdbcTemplate.update("""
                INSERT INTO app_user_profile (
                    user_id, identity_number, school_name, college_name, major_name, active_identity_id
                ) VALUES (?, ?, ?, ?, ?, ?)
                ON CONFLICT (user_id) DO UPDATE
                   SET identity_number = EXCLUDED.identity_number,
                       school_name = EXCLUDED.school_name,
                       college_name = EXCLUDED.college_name,
                       major_name = EXCLUDED.major_name,
                       active_identity_id = EXCLUDED.active_identity_id,
                       updated_at = NOW()
                """, userId, identityNumber, schoolName, collegeName, majorName, activeIdentityId);
    }

    public boolean externalIdentityBelongsToUser(UUID userId, UUID identityId) {
        Boolean exists = userJdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1 FROM external_identity
                     WHERE id = ?
                       AND user_id = ?
                       AND status <> 'UNBOUND'
                )
                """, Boolean.class, identityId, userId);
        return Boolean.TRUE.equals(exists);
    }

    public void upsertExternalIdentityProfile(
            UUID userId,
            UUID identityId,
            String identityNumber,
            String schoolName,
            String collegeName,
            String majorName
    ) {
        if (!externalIdentityBelongsToUser(userId, identityId)) {
            return;
        }
        userJdbcTemplate.update("""
                INSERT INTO external_identity_profile (
                    identity_id, identity_number, school_name, college_name, major_name
                ) VALUES (?, ?, ?, ?, ?)
                ON CONFLICT (identity_id) DO UPDATE
                   SET identity_number = EXCLUDED.identity_number,
                       school_name = EXCLUDED.school_name,
                       college_name = EXCLUDED.college_name,
                       major_name = EXCLUDED.major_name,
                       updated_at = NOW()
                """, identityId, identityNumber, schoolName, collegeName, majorName);
    }

    public Optional<FeishuConfigRecord> findFeishuConfig() {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT enabled, app_id, app_secret, scopes, redirect_uri
                      FROM iam_idp_provider_config
                     WHERE provider = 'feishu'
                    """, (rs, rowNum) -> new FeishuConfigRecord(
                    rs.getBoolean("enabled"),
                    rs.getString("app_id"),
                    rs.getString("app_secret"),
                    rs.getString("scopes"),
                    rs.getString("redirect_uri")
            )));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public FeishuConfigRecord saveFeishuConfig(FeishuConfigRequest request, String appSecret, String scopes) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO iam_idp_provider_config (id, provider, enabled, app_id, app_secret, scopes, redirect_uri)
                VALUES (?, 'feishu', ?, ?, ?, ?, ?)
                ON CONFLICT (provider) DO UPDATE
                   SET enabled = EXCLUDED.enabled,
                       app_id = EXCLUDED.app_id,
                       app_secret = EXCLUDED.app_secret,
                       scopes = EXCLUDED.scopes,
                       redirect_uri = EXCLUDED.redirect_uri,
                       updated_at = NOW()
                """, id,
                Boolean.TRUE.equals(request.enabled()),
                blankToNull(request.appId()),
                appSecret,
                blankToNull(scopes),
                blankToNull(request.redirectUri()));
        return findFeishuConfig().orElseThrow();
    }

    public List<FeishuAppRecord> listFeishuApps() {
        return jdbcTemplate.query("""
                SELECT channel_id, organization, app_id, app_secret, scopes, redirect_uri, enabled
                  FROM iam_feishu_app
                 ORDER BY organization, app_id
                """, (rs, rowNum) -> new FeishuAppRecord(
                rs.getString("channel_id"),
                rs.getString("organization"),
                rs.getString("app_id"),
                rs.getString("app_secret"),
                rs.getString("scopes"),
                rs.getString("redirect_uri"),
                rs.getBoolean("enabled")
        ));
    }

    public boolean hasFeishuAppSync() {
        Integer count = jdbcTemplate.queryForObject(
                "SELECT COUNT(*) FROM iam_feishu_app_sync WHERE id = 1", Integer.class);
        return count != null && count > 0;
    }

    @Transactional
    public void replaceFeishuApps(List<FeishuAppRecord> apps) {
        jdbcTemplate.update("DELETE FROM iam_feishu_app");
        for (FeishuAppRecord app : apps) {
            jdbcTemplate.update("""
                    INSERT INTO iam_feishu_app (
                        id, channel_id, organization, app_id, app_secret, scopes, redirect_uri, enabled
                    ) VALUES (?, ?, ?, ?, ?, ?, ?, ?)
                    """, UUID.randomUUID(), app.channelId(), app.organization(), app.appId(),
                    app.appSecret(), app.scopes(), app.redirectUri(), app.enabled());
        }
        jdbcTemplate.update("""
                INSERT INTO iam_feishu_app_sync (id, synced_at) VALUES (1, NOW())
                ON CONFLICT (id) DO UPDATE SET synced_at = NOW()
                """);
    }

    public Optional<TodayCampusConfigRecord> findTodayCampusConfig() {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT enabled, app_id, app_secret, scopes, redirect_uri
                      FROM iam_idp_provider_config
                     WHERE provider = 'today-campus'
                    """, (rs, rowNum) -> new TodayCampusConfigRecord(
                    rs.getBoolean("enabled"),
                    rs.getString("app_id"),
                    rs.getString("app_secret"),
                    rs.getString("scopes"),
                    rs.getString("redirect_uri")
            )));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public TodayCampusConfigRecord saveTodayCampusConfig(
            TodayCampusConfigRequest request,
            String appSecret,
            String scopes
    ) {
        UUID id = UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO iam_idp_provider_config (id, provider, enabled, app_id, app_secret, scopes, redirect_uri)
                VALUES (?, 'today-campus', ?, ?, ?, ?, ?)
                ON CONFLICT (provider) DO UPDATE
                   SET enabled = EXCLUDED.enabled,
                       app_id = EXCLUDED.app_id,
                       app_secret = EXCLUDED.app_secret,
                       scopes = EXCLUDED.scopes,
                       redirect_uri = EXCLUDED.redirect_uri,
                       updated_at = NOW()
                """, id,
                Boolean.TRUE.equals(request.enabled()),
                blankToNull(request.appId()),
                appSecret,
                blankToNull(scopes),
                blankToNull(request.redirectUri()));
        return findTodayCampusConfig().orElseThrow();
    }

    public List<SmtpMailConfigRecord> findAllSmtpMailConfigs() {
        return jdbcTemplate.query("""
                SELECT id, enabled, host, port, username, password, protocol, from_address, from_name,
                       auth_enabled, starttls_enabled, ssl_enabled,
                       connection_timeout_ms, read_timeout_ms, write_timeout_ms,
                       description, priority, daily_sent_count, last_sent_date, max_daily_sends,
                       imap_host, imap_port, imap_ssl_enabled, purposes
                  FROM iam_smtp_mail_config
                 ORDER BY priority ASC, id ASC
                """, this::mapSmtpMailConfig);
    }

    public Optional<SmtpMailConfigRecord> findSmtpMailConfigById(UUID id) {
        try {
            return Optional.ofNullable(jdbcTemplate.queryForObject("""
                    SELECT id, enabled, host, port, username, password, protocol, from_address, from_name,
                           auth_enabled, starttls_enabled, ssl_enabled,
                           connection_timeout_ms, read_timeout_ms, write_timeout_ms,
                           description, priority, daily_sent_count, last_sent_date, max_daily_sends,
                           imap_host, imap_port, imap_ssl_enabled, purposes
                      FROM iam_smtp_mail_config
                     WHERE id = ?
                    """, this::mapSmtpMailConfig, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public SmtpMailConfigRecord saveSmtpMailConfig(SmtpMailConfigRecord record) {
        UUID id = record.id() != null ? record.id() : UUID.randomUUID();
        jdbcTemplate.update("""
                INSERT INTO iam_smtp_mail_config (
                    id, enabled, host, port, username, password, protocol, from_address, from_name,
                    auth_enabled, starttls_enabled, ssl_enabled,
                    connection_timeout_ms, read_timeout_ms, write_timeout_ms,
                    description, priority, daily_sent_count, last_sent_date, max_daily_sends,
                    imap_host, imap_port, imap_ssl_enabled, purposes
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                ON CONFLICT (id) DO UPDATE
                   SET enabled = EXCLUDED.enabled,
                       host = EXCLUDED.host,
                       port = EXCLUDED.port,
                       username = EXCLUDED.username,
                       password = EXCLUDED.password,
                       protocol = EXCLUDED.protocol,
                       from_address = EXCLUDED.from_address,
                       from_name = EXCLUDED.from_name,
                       auth_enabled = EXCLUDED.auth_enabled,
                       starttls_enabled = EXCLUDED.starttls_enabled,
                       ssl_enabled = EXCLUDED.ssl_enabled,
                       connection_timeout_ms = EXCLUDED.connection_timeout_ms,
                       read_timeout_ms = EXCLUDED.read_timeout_ms,
                       write_timeout_ms = EXCLUDED.write_timeout_ms,
                       description = EXCLUDED.description,
                       priority = EXCLUDED.priority,
                       max_daily_sends = EXCLUDED.max_daily_sends,
                       imap_host = EXCLUDED.imap_host,
                       imap_port = EXCLUDED.imap_port,
                       imap_ssl_enabled = EXCLUDED.imap_ssl_enabled,
                       purposes = EXCLUDED.purposes,
                       updated_at = NOW()
                """, id,
                record.enabled(),
                blankToNull(record.host()),
                record.port(),
                blankToNull(record.username()),
                record.password(),
                blankToNull(record.protocol()),
                blankToNull(record.fromAddress()),
                blankToNull(record.fromName()),
                record.authEnabled(),
                record.starttlsEnabled(),
                record.sslEnabled(),
                record.connectionTimeoutMs(),
                record.readTimeoutMs(),
                record.writeTimeoutMs(),
                blankToNull(record.description()),
                record.priority(),
                record.dailySentCount(),
                record.lastSentDate(),
                record.maxDailySends(),
                blankToNull(record.imapHost()),
                record.imapPort(),
                record.imapSslEnabled(),
                blankToNull(record.purposes()));
        return findSmtpMailConfigById(id).orElseThrow();
    }

    public void deleteSmtpMailConfig(UUID id) {
        jdbcTemplate.update("DELETE FROM iam_smtp_mail_config WHERE id = ?", id);
    }

    public void incrementSmtpDailySentCount(UUID id, LocalDate today) {
        jdbcTemplate.update("""
                UPDATE iam_smtp_mail_config
                   SET daily_sent_count = CASE
                           WHEN last_sent_date = ? THEN daily_sent_count + 1
                           ELSE 1
                       END,
                       last_sent_date = ?,
                       updated_at = NOW()
                 WHERE id = ?
                """, today, today, id);
    }

    public void createEmailVerificationCode(
            String email,
            String purpose,
            String codeHash,
            String codeSalt,
            OffsetDateTime expiresAt
    ) {
        userJdbcTemplate.update("""
                INSERT INTO iam_email_verification_code (
                    id, email, purpose, code_hash, code_salt, expires_at
                ) VALUES (?, ?, ?, ?, ?, ?)
                """, UUID.randomUUID(), email, purpose, codeHash, codeSalt, expiresAt);
    }

    public Optional<EmailVerificationRecord> findLatestUsableEmailVerification(String email, String purpose) {
        try {
            return Optional.ofNullable(userJdbcTemplate.queryForObject("""
                    SELECT id, email, purpose, code_hash, code_salt, attempts, sent_at, expires_at, consumed_at
                      FROM iam_email_verification_code
                     WHERE email = ?
                       AND purpose = ?
                       AND consumed_at IS NULL
                       AND expires_at > NOW()
                     ORDER BY sent_at DESC
                     LIMIT 1
                    """, this::mapEmailVerification, email, purpose));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public boolean existsRecentEmailVerification(String email, String purpose, int seconds) {
        Boolean exists = userJdbcTemplate.queryForObject("""
                SELECT EXISTS (
                    SELECT 1
                      FROM iam_email_verification_code
                     WHERE email = ?
                       AND purpose = ?
                       AND sent_at > NOW() - (? * INTERVAL '1 second')
                )
                """, Boolean.class, email, purpose, seconds);
        return Boolean.TRUE.equals(exists);
    }

    public long countRecentEmailVerification(String email, String purpose, int seconds) {
        Long total = userJdbcTemplate.queryForObject("""
                SELECT COUNT(*)
                  FROM iam_email_verification_code
                 WHERE email = ?
                   AND purpose = ?
                   AND sent_at > NOW() - (? * INTERVAL '1 second')
                """, Long.class, email, purpose, seconds);
        return total == null ? 0 : total;
    }

    public void incrementEmailVerificationAttempts(UUID id) {
        userJdbcTemplate.update("""
                UPDATE iam_email_verification_code
                   SET attempts = attempts + 1
                 WHERE id = ?
                """, id);
    }

    public void consumeEmailVerificationCode(UUID id) {
        userJdbcTemplate.update("""
                UPDATE iam_email_verification_code
                   SET consumed_at = NOW()
                 WHERE id = ?
                   AND consumed_at IS NULL
                """, id);
    }

    public void upsertFeishuIdentity(
            UUID userId,
            String openId,
            String unionId,
            String feishuUserId,
            String tenantKey,
            String employeeNo,
            String rawProfileJson
    ) {
        userJdbcTemplate.update("""
                INSERT INTO feishu_identity (
                    user_id, open_id, union_id, feishu_user_id, tenant_key, employee_no, raw_profile
                ) VALUES (?, ?, ?, ?, ?, ?, ?::jsonb)
                ON CONFLICT (user_id) DO UPDATE
                   SET open_id = EXCLUDED.open_id,
                       union_id = EXCLUDED.union_id,
                       feishu_user_id = EXCLUDED.feishu_user_id,
                       tenant_key = EXCLUDED.tenant_key,
                       employee_no = EXCLUDED.employee_no,
                       raw_profile = EXCLUDED.raw_profile,
                       updated_at = NOW()
                """, userId, openId, unionId, feishuUserId, tenantKey, employeeNo, rawProfileJson);
    }

    public UUID upsertExternalIdentity(
            UUID userId,
            UUID organizationId,
            UUID idpId,
            String provider,
            String externalSubjectId,
            String providerUserId,
            String openId,
            String unionId,
            String tenantKey,
            String employeeNo,
            String displayLabel,
            String rawProfileJson
    ) {
        UUID id = UUID.randomUUID();
        return userJdbcTemplate.queryForObject("""
                INSERT INTO external_identity (
                    id, user_id, organization_id, idp_id, provider, external_subject_id,
                    provider_user_id, open_id, union_id, tenant_key, employee_no,
                    display_label, raw_profile, status
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, 'BOUND')
                ON CONFLICT (organization_id, idp_id, external_subject_id)
                    WHERE organization_id IS NOT NULL AND idp_id IS NOT NULL
                DO UPDATE
                   SET user_id = EXCLUDED.user_id,
                       provider = EXCLUDED.provider,
                       provider_user_id = EXCLUDED.provider_user_id,
                       open_id = EXCLUDED.open_id,
                       union_id = EXCLUDED.union_id,
                       tenant_key = EXCLUDED.tenant_key,
                       employee_no = EXCLUDED.employee_no,
                       display_label = EXCLUDED.display_label,
                       raw_profile = EXCLUDED.raw_profile,
                       status = 'BOUND',
                       updated_at = NOW()
                RETURNING id
                """, UUID.class, id, userId, organizationId, idpId, provider, externalSubjectId,
                providerUserId, openId, unionId, tenantKey, employeeNo, displayLabel, rawProfileJson);
    }

    public UUID upsertExternalIdentity(
            UUID userId,
            String provider,
            String externalSubjectId,
            String providerUserId,
            String openId,
            String unionId,
            String tenantKey,
            String employeeNo,
            String displayLabel,
            String rawProfileJson
    ) {
        UUID id = UUID.randomUUID();
        return userJdbcTemplate.queryForObject("""
                INSERT INTO external_identity (
                    id, user_id, provider, external_subject_id, provider_user_id,
                    open_id, union_id, tenant_key, employee_no, display_label, raw_profile, status
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?::jsonb, 'BOUND')
                ON CONFLICT (provider, external_subject_id)
                    WHERE organization_id IS NULL AND idp_id IS NULL
                DO UPDATE
                   SET user_id = EXCLUDED.user_id,
                       provider_user_id = EXCLUDED.provider_user_id,
                       open_id = EXCLUDED.open_id,
                       union_id = EXCLUDED.union_id,
                       tenant_key = EXCLUDED.tenant_key,
                       employee_no = EXCLUDED.employee_no,
                       display_label = EXCLUDED.display_label,
                       raw_profile = EXCLUDED.raw_profile,
                       status = 'BOUND',
                       updated_at = NOW()
                RETURNING id
                """, UUID.class, id, userId, provider, externalSubjectId, providerUserId, openId, unionId, tenantKey,
                employeeNo, displayLabel, rawProfileJson);
    }

    public boolean unbindExternalIdentity(UUID userId, UUID identityId) {
        int updated = userJdbcTemplate.update("""
                UPDATE external_identity
                   SET status = 'UNBOUND',
                       updated_at = NOW()
                 WHERE id = ?
                   AND user_id = ?
                """, identityId, userId);
        return updated > 0;
    }

    private String buildUserFilterWhere(
            String query,
            String queryType,
            AuthRole role,
            String status,
            String unit,
            String collegeName,
            String majorName,
            List<Object> args
    ) {
        List<String> clauses = new ArrayList<>();
        if (query != null && !query.isBlank()) {
            String pattern = "%" + query.trim().toLowerCase() + "%";
            switch (queryType == null ? "all" : queryType) {
                case "uuid" -> {
                    clauses.add("lower(u.id::text) LIKE ?");
                    args.add(pattern);
                }
                case "username" -> {
                    clauses.add("lower(u.username) LIKE ?");
                    args.add(pattern);
                }
                case "name" -> {
                    clauses.add("(lower(COALESCE(u.display_name_zh, '')) LIKE ? OR lower(COALESCE(u.display_name_en, '')) LIKE ?)");
                    args.add(pattern);
                    args.add(pattern);
                }
                case "email" -> {
                    clauses.add("lower(COALESCE(u.email, '')) LIKE ?");
                    args.add(pattern);
                }
                case "mobile" -> {
                    clauses.add("lower(COALESCE(u.mobile, '')) LIKE ?");
                    args.add(pattern);
                }
                case "identityNumber" -> {
                    clauses.add("lower(COALESCE(p.identity_number, '')) LIKE ?");
                    args.add(pattern);
                }
                default -> {
                    clauses.add("""
                            (
                                lower(u.id::text) LIKE ?
                             OR lower(u.username) LIKE ?
                             OR lower(COALESCE(u.display_name_zh, '')) LIKE ?
                             OR lower(COALESCE(u.display_name_en, '')) LIKE ?
                             OR lower(COALESCE(u.mobile, '')) LIKE ?
                             OR lower(COALESCE(u.email, '')) LIKE ?
                             OR lower(COALESCE(u.department_info, '')) LIKE ?
                             OR lower(COALESCE(p.identity_number, '')) LIKE ?
                             OR lower(COALESCE(p.school_name, '')) LIKE ?
                             OR lower(COALESCE(p.college_name, '')) LIKE ?
                             OR lower(COALESCE(p.major_name, '')) LIKE ?
                            )
                            """);
                    for (int i = 0; i < 11; i++) {
                        args.add(pattern);
                    }
                }
            }
        }
        if (role != null) {
            clauses.add("""
                    EXISTS (
                        SELECT 1
                          FROM app_user_role r
                         WHERE r.user_id = u.id
                           AND r.role = ?
                    )
                    """);
            args.add(role.name());
        }
        if (status != null && !status.isBlank()) {
            clauses.add("u.status = ?");
            args.add(status.trim());
        }
        if (unit != null && !unit.isBlank()) {
            String pattern = "%" + unit.trim().toLowerCase() + "%";
            clauses.add("(lower(COALESCE(p.school_name, '')) LIKE ? OR lower(COALESCE(u.department_info, '')) LIKE ?)");
            args.add(pattern);
            args.add(pattern);
        }
        if (collegeName != null && !collegeName.isBlank()) {
            clauses.add("lower(COALESCE(p.college_name, '')) LIKE ?");
            args.add("%" + collegeName.trim().toLowerCase() + "%");
        }
        if (majorName != null && !majorName.isBlank()) {
            clauses.add("lower(COALESCE(p.major_name, '')) LIKE ?");
            args.add("%" + majorName.trim().toLowerCase() + "%");
        }
        if (clauses.isEmpty()) {
            return "";
        }
        return " WHERE " + String.join(" AND ", clauses);
    }

    private Optional<UserRecord> queryUser(String sql, Object... args) {
        try {
            return Optional.ofNullable(userJdbcTemplate.queryForObject(sql, this::mapUser, args));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    private UserRecord mapUser(ResultSet rs, int rowNum) throws SQLException {
        return new UserRecord(
                rs.getObject("id", UUID.class),
                rs.getString("username"),
                rs.getString("password_hash"),
                rs.getString("password_salt"),
                rs.getString("password_algo"),
                rs.getString("password_subject"),
                rs.getString("display_name_zh"),
                rs.getString("display_name_en"),
                rs.getString("avatar_url"),
                rs.getString("mobile"),
                rs.getString("email"),
                rs.getString("department_info"),
                rs.getString("status")
        );
    }

    private ExternalIdentityRecord mapExternalIdentity(ResultSet rs, int rowNum) throws SQLException {
        return new ExternalIdentityRecord(
                rs.getObject("id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("provider"),
                rs.getString("external_subject_id"),
                rs.getString("provider_user_id"),
                rs.getString("open_id"),
                rs.getString("union_id"),
                rs.getString("tenant_key"),
                rs.getString("employee_no"),
                rs.getString("display_label"),
                rs.getString("status")
        );
    }

    private UserProfileRecord mapUserProfile(ResultSet rs, int rowNum) throws SQLException {
        return new UserProfileRecord(
                rs.getObject("user_id", UUID.class),
                rs.getString("identity_number"),
                rs.getString("school_name"),
                rs.getString("college_name"),
                rs.getString("major_name"),
                rs.getString("active_identity_id")
        );
    }

    private ExternalIdentityProfileRecord mapExternalIdentityProfile(ResultSet rs, int rowNum) throws SQLException {
        return new ExternalIdentityProfileRecord(
                rs.getObject("identity_id", UUID.class),
                rs.getString("identity_number"),
                rs.getString("school_name"),
                rs.getString("college_name"),
                rs.getString("major_name")
        );
    }

    private SmtpMailConfigRecord mapSmtpMailConfig(ResultSet rs, int rowNum) throws SQLException {
        return new SmtpMailConfigRecord(
                rs.getObject("id", UUID.class),
                rs.getBoolean("enabled"),
                rs.getString("host"),
                rs.getInt("port"),
                rs.getString("username"),
                rs.getString("password"),
                rs.getString("protocol"),
                rs.getString("from_address"),
                rs.getString("from_name"),
                rs.getBoolean("auth_enabled"),
                rs.getBoolean("starttls_enabled"),
                rs.getBoolean("ssl_enabled"),
                rs.getInt("connection_timeout_ms"),
                rs.getInt("read_timeout_ms"),
                rs.getInt("write_timeout_ms"),
                rs.getString("description"),
                rs.getInt("priority"),
                rs.getInt("daily_sent_count"),
                rs.getObject("last_sent_date", LocalDate.class),
                rs.getInt("max_daily_sends"),
                rs.getString("imap_host"),
                rs.getInt("imap_port"),
                rs.getBoolean("imap_ssl_enabled"),
                rs.getString("purposes")
        );
    }

    private EmailVerificationRecord mapEmailVerification(ResultSet rs, int rowNum) throws SQLException {
        return new EmailVerificationRecord(
                rs.getObject("id", UUID.class),
                rs.getString("email"),
                rs.getString("purpose"),
                rs.getString("code_hash"),
                rs.getString("code_salt"),
                rs.getInt("attempts"),
                rs.getObject("sent_at", OffsetDateTime.class),
                rs.getObject("expires_at", OffsetDateTime.class),
                rs.getObject("consumed_at", OffsetDateTime.class)
        );
    }

    private static String blankToNull(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }
}
