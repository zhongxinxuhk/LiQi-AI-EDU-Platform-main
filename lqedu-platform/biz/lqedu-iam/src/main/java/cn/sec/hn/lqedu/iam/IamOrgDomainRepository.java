package cn.sec.hn.lqedu.iam;

import org.springframework.dao.DataAccessException;
import org.springframework.dao.EmptyResultDataAccessException;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Repository;

import java.sql.ResultSet;
import java.sql.SQLException;
import java.sql.Timestamp;
import java.time.Instant;
import java.util.List;
import java.util.Optional;
import java.util.UUID;

@Repository
public class IamOrgDomainRepository {

    public record OrgRow(
            UUID id,
            String code,
            String name,
            String shortName,
            String uscc,
            UUID ownerUserId,
            String status
    ) {}

    public record OrgMemberRow(
            UUID id,
            UUID organizationId,
            String orgCode,
            String orgName,
            UUID userId,
            String role,
            String status,
            String memberNo,
            String departmentName,
            Instant joinedAt,
            Instant endedAt
    ) {}

    public record TransitionRequestRow(
            UUID id,
            UUID organizationId,
            UUID userId,
            String fromRole,
            String toRole,
            String reason,
            String evidenceUrl,
            String status,
            UUID reviewerId,
            String reviewComment,
            Instant createdAt,
            Instant reviewedAt
    ) {}

    public record InvitationRow(
            UUID id,
            UUID organizationId,
            String inviteType,
            UUID targetClassId,
            String inviteCode,
            String targetEmailOrMobile,
            UUID createdBy,
            int maxUses,
            int usedCount,
            Instant expiresAt,
            String status
    ) {}

    public record UserTokenStateRow(
            UUID userId,
            String username,
            String status,
            boolean platformAdmin,
            int tokenVersion
    ) {}

    private final JdbcTemplate jdbc;

    public IamOrgDomainRepository(JdbcTemplate jdbc) {
        this.jdbc = jdbc;
    }

    public Optional<UserTokenStateRow> findUserTokenState(UUID userId) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    SELECT id, username, status, is_platform_admin, token_version
                      FROM app_user
                     WHERE id = ?
                    """, (rs, rowNum) -> new UserTokenStateRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("username"),
                    rs.getString("status"),
                    rs.getBoolean("is_platform_admin"),
                    rs.getInt("token_version")
            ), userId));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public int incrementTokenVersion(UUID userId) {
        jdbc.update("UPDATE app_user SET token_version = token_version + 1, updated_at = ? WHERE id = ?",
                Timestamp.from(Instant.now()), userId);
        Integer v = jdbc.queryForObject("SELECT token_version FROM app_user WHERE id = ?", Integer.class, userId);
        return v == null ? 1 : v;
    }

    public void syncAppUserSingleRole(UUID userId, String legacyRole) {
        jdbc.update("DELETE FROM app_user_role WHERE user_id = ?", userId);
        if (legacyRole != null && !legacyRole.isBlank()) {
            jdbc.update("INSERT INTO app_user_role (user_id, role, created_at) VALUES (?, ?, ?)",
                    userId, legacyRole, Timestamp.from(Instant.now()));
        }
    }

    public boolean orgCodeExists(String code) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM iam_organization WHERE code = ?", Long.class, code);
        return c != null && c > 0;
    }

    public boolean usccExists(String uscc) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM iam_organization WHERE unified_social_credit_code = ?", Long.class, uscc);
        return c != null && c > 0;
    }

    public boolean domainExists(String domain) {
        Long c = jdbc.queryForObject("SELECT COUNT(*) FROM iam_organization_domain WHERE lower(domain) = lower(?)", Long.class, domain);
        return c != null && c > 0;
    }

    public OrgRow insertOrganization(String code, String name, String shortName, String uscc, UUID ownerUserId) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO iam_organization (
                    id, channel_id, code, name, short_name, unified_social_credit_code, owner_user_id, status, created_at, updated_at
                ) VALUES (?, NULL, ?, ?, ?, ?, ?, 'ACTIVE', ?, ?)
                """, id, code, name, shortName, uscc, ownerUserId, now, now);
        return new OrgRow(id, code, name, shortName, uscc, ownerUserId, "ACTIVE");
    }

    public void insertPrimaryDomain(UUID orgId, String domain) {
        jdbc.update("""
                INSERT INTO iam_organization_domain (id, organization_id, domain, is_primary, created_at)
                VALUES (?, ?, ?, TRUE, ?)
                """, UUID.randomUUID(), orgId, domain, Timestamp.from(Instant.now()));
    }

    public Optional<OrgRow> findOrganizationById(UUID orgId) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    SELECT id, code, name, short_name, unified_social_credit_code, owner_user_id, status
                      FROM iam_organization
                     WHERE id = ?
                    """, (rs, rowNum) -> new OrgRow(
                    rs.getObject("id", UUID.class),
                    rs.getString("code"),
                    rs.getString("name"),
                    rs.getString("short_name"),
                    rs.getString("unified_social_credit_code"),
                    rs.getObject("owner_user_id", UUID.class),
                    rs.getString("status")
            ), orgId));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public void updateOrganizationOwner(UUID orgId, UUID newOwnerUserId) {
        jdbc.update("UPDATE iam_organization SET owner_user_id = ?, updated_at = ? WHERE id = ?",
                newOwnerUserId, Timestamp.from(Instant.now()), orgId);
    }

    public Optional<OrgMemberRow> findActiveMembershipByUser(UUID userId) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    SELECT m.id, m.organization_id, o.code AS org_code, o.name AS org_name,
                           m.user_id, m.role, m.status, m.member_no, m.department_name, m.joined_at, m.ended_at
                      FROM iam_org_member m
                      JOIN iam_organization o ON o.id = m.organization_id
                     WHERE m.user_id = ?
                       AND m.status = 'ACTIVE'
                    """, this::mapMember, userId));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public List<OrgMemberRow> listOrgMembers(UUID orgId, String role, String status) {
        if (role != null && !role.isBlank()) {
            return jdbc.query("""
                    SELECT m.id, m.organization_id, o.code AS org_code, o.name AS org_name,
                           m.user_id, m.role, m.status, m.member_no, m.department_name, m.joined_at, m.ended_at
                      FROM iam_org_member m
                      JOIN iam_organization o ON o.id = m.organization_id
                     WHERE m.organization_id = ?
                       AND m.role = ?
                       AND m.status = ?
                     ORDER BY m.joined_at DESC
                    """, this::mapMember, orgId, role, status == null || status.isBlank() ? "ACTIVE" : status);
        }
        return jdbc.query("""
                SELECT m.id, m.organization_id, o.code AS org_code, o.name AS org_name,
                       m.user_id, m.role, m.status, m.member_no, m.department_name, m.joined_at, m.ended_at
                  FROM iam_org_member m
                  JOIN iam_organization o ON o.id = m.organization_id
                 WHERE m.organization_id = ?
                   AND m.status = ?
                 ORDER BY m.joined_at DESC
                """, this::mapMember, orgId, status == null || status.isBlank() ? "ACTIVE" : status);
    }

    public UUID insertActiveMember(UUID orgId, UUID userId, String role, String memberNo, String departmentName) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO iam_org_member (
                    id, organization_id, user_id, role, status, member_no, department_name, joined_at, updated_at
                ) VALUES (?, ?, ?, ?, 'ACTIVE', ?, ?, ?, ?)
                """, id, orgId, userId, role, memberNo, departmentName, now, now);
        return id;
    }

    public int closeActiveMember(UUID userId, String targetStatus) {
        Timestamp now = Timestamp.from(Instant.now());
        return jdbc.update("""
                UPDATE iam_org_member
                   SET status = ?, ended_at = ?, updated_at = ?
                 WHERE user_id = ? AND status = 'ACTIVE'
                """, targetStatus, now, now, userId);
    }

    public TransitionRequestRow insertTransitionRequest(
            UUID orgId, UUID userId, String fromRole, String toRole, String reason, String evidenceUrl
    ) {
        UUID id = UUID.randomUUID();
        Instant now = Instant.now();
        jdbc.update("""
                INSERT INTO iam_role_transition_request (
                    id, organization_id, user_id, from_role, to_role, reason, evidence_url, status, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, 'PENDING', ?)
                """, id, orgId, userId, fromRole, toRole, reason, evidenceUrl, Timestamp.from(now));
        return new TransitionRequestRow(id, orgId, userId, fromRole, toRole, reason, evidenceUrl, "PENDING", null, null, now, null);
    }

    public Optional<TransitionRequestRow> findTransitionRequestById(UUID id) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    SELECT id, organization_id, user_id, from_role, to_role, reason, evidence_url,
                           status, reviewer_id, review_comment, created_at, reviewed_at
                      FROM iam_role_transition_request
                     WHERE id = ?
                    """, this::mapTransition, id));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public List<TransitionRequestRow> listTransitionRequests(UUID orgId, String status) {
        if (status != null && !status.isBlank()) {
            return jdbc.query("""
                    SELECT id, organization_id, user_id, from_role, to_role, reason, evidence_url,
                           status, reviewer_id, review_comment, created_at, reviewed_at
                      FROM iam_role_transition_request
                     WHERE organization_id = ? AND status = ?
                     ORDER BY created_at DESC
                    """, this::mapTransition, orgId, status);
        }
        return jdbc.query("""
                SELECT id, organization_id, user_id, from_role, to_role, reason, evidence_url,
                       status, reviewer_id, review_comment, created_at, reviewed_at
                  FROM iam_role_transition_request
                 WHERE organization_id = ?
                 ORDER BY created_at DESC
                """, this::mapTransition, orgId);
    }

    public void updateTransitionDecision(UUID id, String status, UUID reviewerId, String comment) {
        jdbc.update("""
                UPDATE iam_role_transition_request
                   SET status = ?, reviewer_id = ?, review_comment = ?, reviewed_at = ?
                 WHERE id = ?
                """, status, reviewerId, comment, Timestamp.from(Instant.now()), id);
    }

    public InvitationRow insertInvitation(
            UUID orgId,
            String inviteType,
            UUID targetClassId,
            String inviteCode,
            String targetEmailOrMobile,
            UUID createdBy,
            int maxUses,
            Instant expiresAt
    ) {
        UUID id = UUID.randomUUID();
        Timestamp now = Timestamp.from(Instant.now());
        jdbc.update("""
                INSERT INTO iam_org_invitation (
                    id, organization_id, invite_type, target_class_id, invite_code, target_email_or_mobile,
                    created_by, max_uses, used_count, expires_at, status, created_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, 0, ?, 'ACTIVE', ?)
                """, id, orgId, inviteType, targetClassId, inviteCode, targetEmailOrMobile, createdBy, maxUses,
                expiresAt == null ? null : Timestamp.from(expiresAt), now);
        return new InvitationRow(id, orgId, inviteType, targetClassId, inviteCode, targetEmailOrMobile, createdBy, maxUses, 0, expiresAt, "ACTIVE");
    }

    public Optional<InvitationRow> findInvitationByCode(String inviteCode) {
        try {
            return Optional.ofNullable(jdbc.queryForObject("""
                    SELECT id, organization_id, invite_type, target_class_id, invite_code, target_email_or_mobile,
                           created_by, max_uses, used_count, expires_at, status
                      FROM iam_org_invitation
                     WHERE invite_code = ?
                    """, this::mapInvitation, inviteCode));
        } catch (EmptyResultDataAccessException ignored) {
            return Optional.empty();
        }
    }

    public void consumeInvitation(UUID invitationId, int nextUsedCount, int maxUses) {
        String nextStatus = nextUsedCount >= maxUses ? "EXHAUSTED" : "ACTIVE";
        jdbc.update("UPDATE iam_org_invitation SET used_count = ?, status = ? WHERE id = ?",
                nextUsedCount, nextStatus, invitationId);
    }

    public List<String> findLegacyRoles(UUID userId) {
        try {
            return jdbc.queryForList("SELECT role FROM app_user_role WHERE user_id = ?", String.class, userId);
        } catch (DataAccessException ignored) {
            return List.of();
        }
    }

    private OrgMemberRow mapMember(ResultSet rs, int rowNum) throws SQLException {
        Timestamp joined = rs.getTimestamp("joined_at");
        Timestamp ended = rs.getTimestamp("ended_at");
        return new OrgMemberRow(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getString("org_code"),
                rs.getString("org_name"),
                rs.getObject("user_id", UUID.class),
                rs.getString("role"),
                rs.getString("status"),
                rs.getString("member_no"),
                rs.getString("department_name"),
                joined == null ? Instant.now() : joined.toInstant(),
                ended == null ? null : ended.toInstant()
        );
    }

    private TransitionRequestRow mapTransition(ResultSet rs, int rowNum) throws SQLException {
        Timestamp created = rs.getTimestamp("created_at");
        Timestamp reviewed = rs.getTimestamp("reviewed_at");
        return new TransitionRequestRow(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getObject("user_id", UUID.class),
                rs.getString("from_role"),
                rs.getString("to_role"),
                rs.getString("reason"),
                rs.getString("evidence_url"),
                rs.getString("status"),
                rs.getObject("reviewer_id", UUID.class),
                rs.getString("review_comment"),
                created == null ? Instant.now() : created.toInstant(),
                reviewed == null ? null : reviewed.toInstant()
        );
    }

    private InvitationRow mapInvitation(ResultSet rs, int rowNum) throws SQLException {
        Timestamp expires = rs.getTimestamp("expires_at");
        return new InvitationRow(
                rs.getObject("id", UUID.class),
                rs.getObject("organization_id", UUID.class),
                rs.getString("invite_type"),
                rs.getObject("target_class_id", UUID.class),
                rs.getString("invite_code"),
                rs.getString("target_email_or_mobile"),
                rs.getObject("created_by", UUID.class),
                rs.getInt("max_uses"),
                rs.getInt("used_count"),
                expires == null ? null : expires.toInstant(),
                rs.getString("status")
        );
    }
}
