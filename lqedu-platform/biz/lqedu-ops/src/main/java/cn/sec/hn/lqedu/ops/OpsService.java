package cn.sec.hn.lqedu.ops;

import cn.sec.hn.lqedu.common.cache.LqeduRedisClient;
import cn.sec.hn.lqedu.common.error.ApiException;
import cn.sec.hn.lqedu.common.mq.LqeduRabbitPublisher;
import org.springframework.beans.factory.annotation.Autowired;
import org.springframework.http.HttpStatus;
import org.springframework.jdbc.core.JdbcTemplate;
import org.springframework.stereotype.Service;

import java.sql.Timestamp;
import java.time.Instant;
import java.time.LocalDate;
import java.time.format.DateTimeFormatter;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import java.util.UUID;

/**
 * 平台业务运营中后台核心服务：
 * 1) 机构租户入驻与套餐配额管理
 * 2) 全端公告与站内消息触达（支持已读回执与 Redis 缓存失效）
 * 3) 师生客服工单流转与回复闭环
 * 4) 课程/实验模板内容审核与精选运营
 * 5) 运营驾驶舱核心经营指标聚合
 */
@Service
public class OpsService {

    private static final String CACHE_KEY_PUBLIC_ANNOUNCEMENTS = "lqedu:ops:announcements:active:all";
    private static final Set<String> PLAN_TIERS = Set.of("FREE", "STANDARD", "CAMPUS", "ENTERPRISE");
    private static final Set<String> TENANT_STATUSES = Set.of("PENDING", "ACTIVE", "SUSPENDED", "EXPIRED");
    private static final Set<String> TICKET_STATUSES = Set.of("OPEN", "IN_PROGRESS", "RESOLVED", "CLOSED");

    private final JdbcTemplate jdbc;
    private final LqeduRedisClient redisClient;
    private final LqeduRabbitPublisher rabbitPublisher;

    @Autowired
    public OpsService(
            JdbcTemplate jdbc,
            @Autowired(required = false) LqeduRedisClient redisClient,
            @Autowired(required = false) LqeduRabbitPublisher rabbitPublisher
    ) {
        this.jdbc = jdbc;
        this.redisClient = redisClient;
        this.rabbitPublisher = rabbitPublisher;
    }

    // ==================== 1. 运营驾驶舱总览 ====================

    public Map<String, Object> overview() {
        long activeTenants = count("SELECT COUNT(*) FROM ops.ops_tenant_profile WHERE status = 'ACTIVE'");
        long pendingTenants = count("SELECT COUNT(*) FROM ops.ops_tenant_profile WHERE status = 'PENDING'");
        long totalTenants = count("SELECT COUNT(*) FROM ops.ops_tenant_profile");
        long publishedAnnouncements = count("SELECT COUNT(*) FROM ops.ops_announcement WHERE status = 'PUBLISHED'");
        long openTickets = count("SELECT COUNT(*) FROM ops.ops_ticket WHERE status IN ('OPEN','IN_PROGRESS')");
        long totalTickets = count("SELECT COUNT(*) FROM ops.ops_ticket");
        long pendingReviews = count("SELECT COUNT(*) FROM ops.ops_content_review WHERE status = 'PENDING'");
        long featuredContent = count("SELECT COUNT(*) FROM ops.ops_content_review WHERE status = 'APPROVED' AND featured = TRUE");
        long totalGpuHours = count("SELECT COALESCE(SUM(monthly_gpu_hours), 0) FROM ops.ops_tenant_profile WHERE status = 'ACTIVE'");
        long totalStudentSeats = count("SELECT COALESCE(SUM(max_students), 0) FROM ops.ops_tenant_profile WHERE status = 'ACTIVE'");

        Map<String, Object> out = new LinkedHashMap<>();
        out.put("generatedAt", Instant.now().toString());
        out.put("tenants", Map.of(
                "total", totalTenants,
                "active", activeTenants,
                "pending", pendingTenants,
                "totalStudentSeats", totalStudentSeats,
                "totalMonthlyGpuHours", totalGpuHours
        ));
        out.put("announcements", Map.of("published", publishedAnnouncements));
        out.put("tickets", Map.of("open", openTickets, "total", totalTickets));
        out.put("reviews", Map.of("pending", pendingReviews, "featured", featuredContent));
        out.put("pendingTodoTotal", pendingTenants + openTickets + pendingReviews);
        return out;
    }

    // ==================== 2. 机构租户运营与配额 ====================

    public List<Map<String, Object>> listTenants(String status, String keyword) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, org_code, org_name, plan_tier, max_students, max_teachers,
                       monthly_gpu_hours, storage_quota_gb, status, contact_name, contact_email,
                       remark, expires_at, created_at, updated_at
                  FROM ops.ops_tenant_profile WHERE 1=1
                """);
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            args.add(status.trim().toUpperCase(Locale.ROOT));
        }
        if (keyword != null && !keyword.isBlank()) {
            sql.append(" AND (LOWER(org_code) LIKE ? OR LOWER(org_name) LIKE ?)");
            String like = "%" + keyword.trim().toLowerCase(Locale.ROOT) + "%";
            args.add(like);
            args.add(like);
        }
        sql.append(" ORDER BY created_at DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Map<String, Object> createTenant(Map<String, Object> body) {
        String orgCode = requireText(body, "orgCode", "机构编码不能为空").toLowerCase(Locale.ROOT);
        String orgName = requireText(body, "orgName", "机构名称不能为空");
        String planTier = normalizeEnum(optText(body, "planTier"), PLAN_TIERS, "STANDARD");
        String status = normalizeEnum(optText(body, "status"), TENANT_STATUSES, "ACTIVE");
        int maxStudents = positiveInt(body.get("maxStudents"), 500);
        int maxTeachers = positiveInt(body.get("maxTeachers"), 50);
        int gpuHours = Math.max(0, intVal(body.get("monthlyGpuHours"), 200));
        int storageGb = positiveInt(body.get("storageQuotaGb"), 100);
        UUID id = UUID.randomUUID();
        Timestamp expiresAt = parseTimestamp(optText(body, "expiresAt"));

        jdbc.update("""
                INSERT INTO ops.ops_tenant_profile (
                    id, org_code, org_name, plan_tier, max_students, max_teachers,
                    monthly_gpu_hours, storage_quota_gb, status, contact_name, contact_email,
                    remark, expires_at
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id, orgCode, orgName, planTier, maxStudents, maxTeachers,
                gpuHours, storageGb, status, optText(body, "contactName"),
                optText(body, "contactEmail"), optText(body, "remark"), expiresAt);

        publishEvent("ops.tenant.created", Map.of("tenantId", id.toString(), "orgCode", orgCode, "planTier", planTier));
        return getTenantById(id);
    }

    public Map<String, Object> updateTenant(String idStr, Map<String, Object> body) {
        UUID id = parseUuid(idStr);
        Map<String, Object> existing = getTenantById(id);
        String orgName = firstNonBlank(optText(body, "orgName"), str(existing.get("org_name")));
        String planTier = normalizeEnum(optText(body, "planTier"), PLAN_TIERS, str(existing.get("plan_tier")));
        String status = normalizeEnum(optText(body, "status"), TENANT_STATUSES, str(existing.get("status")));
        int maxStudents = body.containsKey("maxStudents") ? positiveInt(body.get("maxStudents"), 500)
                : intVal(existing.get("max_students"), 500);
        int maxTeachers = body.containsKey("maxTeachers") ? positiveInt(body.get("maxTeachers"), 50)
                : intVal(existing.get("max_teachers"), 50);
        int gpuHours = body.containsKey("monthlyGpuHours") ? Math.max(0, intVal(body.get("monthlyGpuHours"), 200))
                : intVal(existing.get("monthly_gpu_hours"), 200);
        int storageGb = body.containsKey("storageQuotaGb") ? positiveInt(body.get("storageQuotaGb"), 100)
                : intVal(existing.get("storage_quota_gb"), 100);

        jdbc.update("""
                UPDATE ops.ops_tenant_profile
                   SET org_name = ?, plan_tier = ?, max_students = ?, max_teachers = ?,
                       monthly_gpu_hours = ?, storage_quota_gb = ?, status = ?,
                       contact_name = COALESCE(?, contact_name),
                       contact_email = COALESCE(?, contact_email),
                       remark = COALESCE(?, remark),
                       updated_at = CURRENT_TIMESTAMP
                 WHERE id = ?
                """,
                orgName, planTier, maxStudents, maxTeachers, gpuHours, storageGb, status,
                optText(body, "contactName"), optText(body, "contactEmail"), optText(body, "remark"), id);

        publishEvent("ops.tenant.quota-updated", Map.of(
                "tenantId", id.toString(), "orgCode", str(existing.get("org_code")),
                "planTier", planTier, "monthlyGpuHours", gpuHours, "status", status));
        return getTenantById(id);
    }

    public Map<String, Object> updateTenantStatus(String idStr, String newStatus) {
        UUID id = parseUuid(idStr);
        String status = normalizeEnum(newStatus, TENANT_STATUSES, null);
        if (status == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "无效租户状态：" + newStatus);
        }
        int updated = jdbc.update(
                "UPDATE ops.ops_tenant_profile SET status = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                status, id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "机构租户不存在");
        }
        publishEvent("ops.tenant.status-changed", Map.of("tenantId", id.toString(), "status", status));
        return getTenantById(id);
    }

    private Map<String, Object> getTenantById(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM ops.ops_tenant_profile WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "机构租户不存在");
        }
        return rows.get(0);
    }

    // ==================== 3. 公告与全端通知中心 ====================

    public List<Map<String, Object>> listAnnouncements(String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT a.id, a.title, a.content, a.category, a.priority, a.target_scope,
                       a.target_value, a.status, a.pinned, a.publish_at, a.expire_at,
                       a.created_by, a.created_at, a.updated_at,
                       (SELECT COUNT(*) FROM ops.ops_announcement_read r WHERE r.announcement_id = a.id) AS read_count
                  FROM ops.ops_announcement a WHERE 1=1
                """);
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND a.status = ?");
            args.add(status.trim().toUpperCase(Locale.ROOT));
        }
        sql.append(" ORDER BY a.pinned DESC, a.created_at DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public List<Map<String, Object>> listPublicAnnouncements(String userId, String role, String orgCode) {
        List<Map<String, Object>> rows = jdbc.queryForList("""
                SELECT a.id, a.title, a.content, a.category, a.priority, a.target_scope,
                       a.target_value, a.pinned, a.publish_at, a.created_by
                  FROM ops.ops_announcement a
                 WHERE a.status = 'PUBLISHED'
                   AND (a.expire_at IS NULL OR a.expire_at > CURRENT_TIMESTAMP)
                 ORDER BY a.pinned DESC, a.publish_at DESC, a.created_at DESC
                 LIMIT 50
                """);
        List<Map<String, Object>> filtered = new ArrayList<>();
        for (Map<String, Object> row : rows) {
            String scope = str(row.get("target_scope")).toUpperCase(Locale.ROOT);
            String target = str(row.get("target_value"));
            boolean match = "ALL".equals(scope)
                    || ("ROLE".equals(scope) && role != null && target.equalsIgnoreCase(role))
                    || ("ORG".equals(scope) && orgCode != null && target.equalsIgnoreCase(orgCode));
            if (!match) {
                continue;
            }
            Map<String, Object> item = new LinkedHashMap<>(row);
            boolean read = false;
            if (userId != null && !userId.isBlank()) {
                Long c = jdbc.queryForObject(
                        "SELECT COUNT(*) FROM ops.ops_announcement_read WHERE announcement_id = ? AND user_id = ?",
                        Long.class, row.get("id"), userId.trim());
                read = c != null && c > 0;
            }
            item.put("read", read);
            filtered.add(item);
        }
        return filtered;
    }

    public Map<String, Object> createAnnouncement(Map<String, Object> body, String actor) {
        String title = requireText(body, "title", "公告标题不能为空");
        String content = requireText(body, "content", "公告内容不能为空");
        String category = firstNonBlank(optText(body, "category"), "SYSTEM").toUpperCase(Locale.ROOT);
        String priority = firstNonBlank(optText(body, "priority"), "NORMAL").toUpperCase(Locale.ROOT);
        String targetScope = firstNonBlank(optText(body, "targetScope"), "ALL").toUpperCase(Locale.ROOT);
        String targetValue = optText(body, "targetValue");
        boolean pinned = Boolean.TRUE.equals(body.get("pinned"));
        boolean publishNow = Boolean.TRUE.equals(body.get("publishNow"));
        String status = publishNow ? "PUBLISHED" : "DRAFT";
        Timestamp publishAt = publishNow ? Timestamp.from(Instant.now()) : null;
        Timestamp expireAt = parseTimestamp(optText(body, "expireAt"));
        UUID id = UUID.randomUUID();

        jdbc.update("""
                INSERT INTO ops.ops_announcement (
                    id, title, content, category, priority, target_scope, target_value,
                    status, pinned, publish_at, expire_at, created_by
                ) VALUES (?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?, ?)
                """,
                id, title, content, category, priority, targetScope, targetValue,
                status, pinned, publishAt, expireAt, firstNonBlank(actor, "platform-ops"));

        invalidateAnnouncementCache();
        if (publishNow) {
            publishEvent("ops.announcement.published", Map.of("id", id.toString(), "title", title, "priority", priority));
        }
        return getAnnouncementById(id);
    }

    public Map<String, Object> publishAnnouncement(String idStr) {
        UUID id = parseUuid(idStr);
        int updated = jdbc.update("""
                UPDATE ops.ops_announcement
                   SET status = 'PUBLISHED', publish_at = COALESCE(publish_at, CURRENT_TIMESTAMP),
                       updated_at = CURRENT_TIMESTAMP
                 WHERE id = ?
                """, id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "公告不存在");
        }
        invalidateAnnouncementCache();
        Map<String, Object> row = getAnnouncementById(id);
        publishEvent("ops.announcement.published", Map.of("id", id.toString(), "title", str(row.get("title"))));
        return row;
    }

    public Map<String, Object> archiveAnnouncement(String idStr) {
        UUID id = parseUuid(idStr);
        int updated = jdbc.update("""
                UPDATE ops.ops_announcement
                   SET status = 'ARCHIVED', updated_at = CURRENT_TIMESTAMP
                 WHERE id = ?
                """, id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "公告不存在");
        }
        invalidateAnnouncementCache();
        return getAnnouncementById(id);
    }

    public Map<String, Object> markAnnouncementRead(String idStr, String userId) {
        UUID id = parseUuid(idStr);
        getAnnouncementById(id);
        String uid = firstNonBlank(userId, "anonymous");
        Long exists = jdbc.queryForObject(
                "SELECT COUNT(*) FROM ops.ops_announcement_read WHERE announcement_id = ? AND user_id = ?",
                Long.class, id, uid);
        if (exists == null || exists == 0) {
            jdbc.update("INSERT INTO ops.ops_announcement_read (announcement_id, user_id) VALUES (?, ?)", id, uid);
        }
        return Map.of("ok", true, "announcementId", id.toString(), "userId", uid);
    }

    private Map<String, Object> getAnnouncementById(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM ops.ops_announcement WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "公告不存在");
        }
        return rows.get(0);
    }

    // ==================== 4. 工单与客服中心 ====================

    public List<Map<String, Object>> listTickets(String status, String reporterUserId) {
        StringBuilder sql = new StringBuilder("""
                SELECT t.id, t.ticket_no, t.category, t.priority, t.status, t.title, t.description,
                       t.reporter_user_id, t.reporter_name, t.org_code, t.assignee_name,
                       t.resolution_note, t.created_at, t.updated_at,
                       (SELECT COUNT(*) FROM ops.ops_ticket_reply r WHERE r.ticket_id = t.id) AS reply_count
                  FROM ops.ops_ticket t WHERE 1=1
                """);
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND t.status = ?");
            args.add(status.trim().toUpperCase(Locale.ROOT));
        }
        if (reporterUserId != null && !reporterUserId.isBlank()) {
            sql.append(" AND t.reporter_user_id = ?");
            args.add(reporterUserId.trim());
        }
        sql.append(" ORDER BY t.created_at DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Map<String, Object> createTicket(Map<String, Object> body, String userId, String userName) {
        String title = requireText(body, "title", "工单标题不能为空");
        String description = requireText(body, "description", "问题描述不能为空");
        String category = firstNonBlank(optText(body, "category"), "LAB_ENV").toUpperCase(Locale.ROOT);
        String priority = firstNonBlank(optText(body, "priority"), "MEDIUM").toUpperCase(Locale.ROOT);
        String orgCode = firstNonBlank(optText(body, "orgCode"), "default");
        UUID id = UUID.randomUUID();
        String ticketNo = "TK-" + LocalDate.now().format(DateTimeFormatter.BASIC_ISO_DATE)
                + "-" + id.toString().substring(0, 6).toUpperCase(Locale.ROOT);

        jdbc.update("""
                INSERT INTO ops.ops_ticket (
                    id, ticket_no, category, priority, status, title, description,
                    reporter_user_id, reporter_name, org_code
                ) VALUES (?, ?, ?, ?, 'OPEN', ?, ?, ?, ?, ?)
                """,
                id, ticketNo, category, priority, title, description,
                firstNonBlank(userId, optText(body, "reporterUserId")),
                firstNonBlank(userName, optText(body, "reporterName"), "匿名用户"),
                orgCode);

        publishEvent("ops.ticket.created", Map.of("ticketNo", ticketNo, "category", category, "priority", priority));
        return getTicketDetail(id.toString());
    }

    public Map<String, Object> getTicketDetail(String idStr) {
        UUID id = parseUuid(idStr);
        List<Map<String, Object>> rows = jdbc.queryForList("SELECT * FROM ops.ops_ticket WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "工单不存在");
        }
        Map<String, Object> detail = new LinkedHashMap<>(rows.get(0));
        detail.put("replies", jdbc.queryForList(
                "SELECT id, author_name, author_role, content, created_at FROM ops.ops_ticket_reply WHERE ticket_id = ? ORDER BY created_at ASC",
                id));
        return detail;
    }

    public Map<String, Object> replyTicket(String idStr, String content, String authorName, String authorRole) {
        UUID id = parseUuid(idStr);
        getTicketDetail(idStr);
        if (content == null || content.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "回复内容不能为空");
        }
        jdbc.update("""
                INSERT INTO ops.ops_ticket_reply (id, ticket_id, author_name, author_role, content)
                VALUES (?, ?, ?, ?, ?)
                """, UUID.randomUUID(), id, firstNonBlank(authorName, "平台运营"),
                firstNonBlank(authorRole, "OPS"), content.trim());
        jdbc.update("""
                UPDATE ops.ops_ticket
                   SET status = CASE WHEN status = 'OPEN' THEN 'IN_PROGRESS' ELSE status END,
                       assignee_name = COALESCE(assignee_name, ?),
                       updated_at = CURRENT_TIMESTAMP
                 WHERE id = ?
                """, firstNonBlank(authorName, "平台运营"), id);
        return getTicketDetail(idStr);
    }

    public Map<String, Object> updateTicketStatus(String idStr, String newStatus, String assignee, String resolutionNote) {
        UUID id = parseUuid(idStr);
        String status = normalizeEnum(newStatus, TICKET_STATUSES, null);
        if (status == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "无效工单状态：" + newStatus);
        }
        int updated = jdbc.update("""
                UPDATE ops.ops_ticket
                   SET status = ?,
                       assignee_name = COALESCE(?, assignee_name),
                       resolution_note = COALESCE(?, resolution_note),
                       updated_at = CURRENT_TIMESTAMP
                 WHERE id = ?
                """, status, blankToNull(assignee), blankToNull(resolutionNote), id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "工单不存在");
        }
        publishEvent("ops.ticket.status-changed", Map.of("ticketId", id.toString(), "status", status));
        return getTicketDetail(idStr);
    }

    // ==================== 5. 课程/实验模板内容审核与精选运营 ====================

    public List<Map<String, Object>> listReviews(String status) {
        StringBuilder sql = new StringBuilder("""
                SELECT id, content_type, content_id, content_title, org_code, submitter_name,
                       status, featured, tags, reviewer_name, review_comment, reviewed_at,
                       created_at, updated_at
                  FROM ops.ops_content_review WHERE 1=1
                """);
        List<Object> args = new ArrayList<>();
        if (status != null && !status.isBlank()) {
            sql.append(" AND status = ?");
            args.add(status.trim().toUpperCase(Locale.ROOT));
        }
        sql.append(" ORDER BY featured DESC, created_at DESC");
        return jdbc.queryForList(sql.toString(), args.toArray());
    }

    public Map<String, Object> submitReview(Map<String, Object> body, String submitter) {
        String contentType = firstNonBlank(optText(body, "contentType"), "LAB_TEMPLATE").toUpperCase(Locale.ROOT);
        String contentId = firstNonBlank(optText(body, "contentId"), UUID.randomUUID().toString());
        String contentTitle = requireText(body, "contentTitle", "审核内容标题不能为空");
        UUID id = UUID.randomUUID();
        jdbc.update("""
                INSERT INTO ops.ops_content_review (
                    id, content_type, content_id, content_title, org_code, submitter_name, status, tags
                ) VALUES (?, ?, ?, ?, ?, ?, 'PENDING', ?)
                """,
                id, contentType, contentId, contentTitle,
                firstNonBlank(optText(body, "orgCode"), "default"),
                firstNonBlank(submitter, optText(body, "submitterName"), "teacher"),
                optText(body, "tags"));
        return getReviewById(id);
    }

    public Map<String, Object> decideReview(String idStr, String decision, String reviewer, String comment, Boolean featured) {
        UUID id = parseUuid(idStr);
        String status = "APPROVE".equalsIgnoreCase(decision) ? "APPROVED"
                : "REJECT".equalsIgnoreCase(decision) ? "REJECTED" : "OFFLINE";
        boolean isFeatured = "APPROVED".equals(status) && Boolean.TRUE.equals(featured);
        int updated = jdbc.update("""
                UPDATE ops.ops_content_review
                   SET status = ?, featured = ?, reviewer_name = ?, review_comment = ?,
                       reviewed_at = CURRENT_TIMESTAMP, updated_at = CURRENT_TIMESTAMP
                 WHERE id = ?
                """, status, isFeatured, firstNonBlank(reviewer, "platform-ops"), comment, id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "审核单不存在");
        }
        publishEvent("ops.content.reviewed", Map.of("reviewId", id.toString(), "status", status, "featured", isFeatured));
        return getReviewById(id);
    }

    public Map<String, Object> toggleFeatured(String idStr, boolean featured) {
        UUID id = parseUuid(idStr);
        int updated = jdbc.update(
                "UPDATE ops.ops_content_review SET featured = ?, updated_at = CURRENT_TIMESTAMP WHERE id = ?",
                featured, id);
        if (updated == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "审核单不存在");
        }
        return getReviewById(id);
    }

    private Map<String, Object> getReviewById(UUID id) {
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT * FROM ops.ops_content_review WHERE id = ?", id);
        if (rows.isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "审核单不存在");
        }
        return rows.get(0);
    }

    // ==================== 内部工具方法 ====================

    private void invalidateAnnouncementCache() {
        if (redisClient != null && redisClient.isEnabled()) {
            redisClient.delete(CACHE_KEY_PUBLIC_ANNOUNCEMENTS);
        }
    }

    // ==================== 用户偏好跨端持久化（通知/隐私/收件箱状态） ====================

    public Map<String, String> getUserPreferences(String userId) {
        if (userId == null || userId.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少用户标识 X-LQEdu-User-Id");
        }
        List<Map<String, Object>> rows = jdbc.queryForList(
                "SELECT pref_key, pref_value FROM ops.ops_user_preference WHERE user_id = ? ORDER BY pref_key ASC",
                userId.trim()
        );
        Map<String, String> result = new LinkedHashMap<>();
        for (Map<String, Object> row : rows) {
            result.put(str(row.get("pref_key")), str(row.get("pref_value")));
        }
        return result;
    }

    public Map<String, Object> saveUserPreference(String userId, String prefKey, String prefValue) {
        if (userId == null || userId.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "缺少用户标识 X-LQEdu-User-Id");
        }
        if (prefKey == null || prefKey.isBlank() || prefKey.length() > 120) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "偏好键 prefKey 无效");
        }
        String value = prefValue == null ? "{}" : prefValue;
        String uid = userId.trim();
        String key = prefKey.trim();
        int updated = jdbc.update(
                "UPDATE ops.ops_user_preference SET pref_value = ?, updated_at = NOW() WHERE user_id = ? AND pref_key = ?",
                value, uid, key
        );
        if (updated == 0) {
            jdbc.update(
                    "INSERT INTO ops.ops_user_preference (user_id, pref_key, pref_value, updated_at) VALUES (?, ?, ?, NOW())",
                    uid, key, value
            );
        }
        return Map.of("userId", uid, "prefKey", key, "saved", true, "updatedAt", Instant.now().toString());
    }

    private void publishEvent(String routingKey, Map<String, Object> payload) {
        if (rabbitPublisher != null && rabbitPublisher.isEnabled()) {
            rabbitPublisher.publish(routingKey, null, payload);
        }
    }

    private long count(String sql) {
        Long val = jdbc.queryForObject(sql, Long.class);
        return val == null ? 0L : val;
    }

    private static UUID parseUuid(String raw) {
        try {
            return UUID.fromString(raw.trim());
        } catch (Exception ex) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "无效 UUID：" + raw);
        }
    }

    private static String requireText(Map<String, Object> body, String key, String msg) {
        String val = optText(body, key);
        if (val == null || val.isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, msg);
        }
        return val;
    }

    private static String optText(Map<String, Object> body, String key) {
        if (body == null) return null;
        Object v = body.get(key);
        if (v == null) return null;
        String s = String.valueOf(v).trim();
        return s.isEmpty() ? null : s;
    }

    private static String firstNonBlank(String... values) {
        for (String v : values) {
            if (v != null && !v.isBlank()) return v.trim();
        }
        return "";
    }

    private static String blankToNull(String raw) {
        return raw == null || raw.isBlank() ? null : raw.trim();
    }

    private static String str(Object obj) {
        return obj == null ? "" : String.valueOf(obj);
    }

    private static String normalizeEnum(String raw, Set<String> allowed, String fallback) {
        if (raw == null || raw.isBlank()) return fallback;
        String up = raw.trim().toUpperCase(Locale.ROOT);
        return allowed.contains(up) ? up : fallback;
    }

    private static int intVal(Object raw, int fallback) {
        if (raw instanceof Number n) return n.intValue();
        if (raw != null) {
            try {
                return Integer.parseInt(String.valueOf(raw).trim());
            } catch (NumberFormatException ignored) {
            }
        }
        return fallback;
    }

    private static int positiveInt(Object raw, int fallback) {
        int val = intVal(raw, fallback);
        return val > 0 ? val : fallback;
    }

    private static Timestamp parseTimestamp(String iso) {
        if (iso == null || iso.isBlank()) return null;
        try {
            return Timestamp.from(Instant.parse(iso.trim()));
        } catch (Exception ignored) {
            return null;
        }
    }
}
