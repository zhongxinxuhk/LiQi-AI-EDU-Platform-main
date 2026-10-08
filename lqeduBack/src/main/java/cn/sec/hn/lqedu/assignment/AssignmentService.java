package cn.sec.hn.lqedu.assignment;

import cn.sec.hn.lqedu.course.CourseCurriculumRepository;
import cn.sec.hn.lqedu.course.CourseRepository;
import cn.sec.hn.lqedu.iam.ApiException;
import cn.sec.hn.lqedu.learning.LearningEventRepository;
import cn.sec.hn.lqedu.learning.LearningEventType;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.net.URI;
import java.net.URISyntaxException;
import java.time.OffsetDateTime;
import java.util.List;
import java.util.Locale;
import java.util.UUID;
import java.util.regex.Pattern;

@Service
public class AssignmentService {
    /** 提交文件链接长度上限（与浏览器地址栏常用上限同量级）。 */
    private static final int MAX_FILE_URL_LENGTH = 2048;

    /** 站内相对路径白名单：仅 URL path 合法字符，防控制字符 / 引号 / 反斜杠等注入面。 */
    private static final Pattern SITE_RELATIVE_FILE_URL =
            Pattern.compile("^/[A-Za-z0-9._~!$&'()*+,;=:@%/-]*$");

    private final AssignmentRepository repository;
    private final CourseRepository courseRepository;
    private final CourseCurriculumRepository curriculumRepository;
    private final LearningEventRepository learningEventRepository;

    public AssignmentService(AssignmentRepository repository,
                             CourseRepository courseRepository,
                             CourseCurriculumRepository curriculumRepository,
                             LearningEventRepository learningEventRepository) {
        this.repository = repository;
        this.courseRepository = courseRepository;
        this.curriculumRepository = curriculumRepository;
        this.learningEventRepository = learningEventRepository;
    }

    /* ── 教师维度 ── */

    public AssignmentPageResponse teacherListAssignments(
            UUID teacherId, UUID courseId, String status, int page, int pageSize) {
        requireNotNull(teacherId, "教师不能为空。");
        if (courseId != null) {
            ensureTeacherOwnsCourse(teacherId, courseId);
        }
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        // 无条件按「该教师的有效课程」收窄：未传 courseId 时也不得返回全平台作业
        List<AssignmentResponse> items = repository
                .listAssignmentsForTeacher(teacherId, courseId, clean(status), normalizedPageSize, offset)
                .stream().map(this::toResponse).toList();
        long total = repository.countAssignmentsForTeacher(teacherId, courseId, clean(status));
        return new AssignmentPageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public AssignmentResponse teacherCreateAssignment(
            UUID teacherId, AssignmentUpsertRequest request) {
        requireTitle(request);
        ensureTeacherOwnsCourse(teacherId, request.courseId());
        AssignmentRecord created = repository.createAssignment(request, teacherId);
        return toResponse(created);
    }

    public AssignmentResponse teacherPublishAssignment(UUID teacherId, UUID assignmentId) {
        AssignmentRecord record = ensureTeacherOwnsAssignment(teacherId, assignmentId);
        if (!"DRAFT".equals(record.status())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "仅草稿状态可发布。");
        }
        return toResponse(repository.updateAssignmentStatus(assignmentId, "PUBLISHED")
                .orElse(record));
    }

    public AssignmentResponse teacherCloseAssignment(UUID teacherId, UUID assignmentId) {
        ensureTeacherOwnsAssignment(teacherId, assignmentId);
        return toResponse(repository.updateAssignmentStatus(assignmentId, "CLOSED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业不存在。")));
    }

    public SubmissionPageResponse teacherListSubmissions(
            UUID teacherId, UUID assignmentId, int page, int pageSize) {
        ensureTeacherOwnsAssignment(teacherId, assignmentId);
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<SubmissionResponse> items = repository
                .listSubmissions(assignmentId, normalizedPageSize, offset)
                .stream().map(this::toResponse).toList();
        long total = repository.countSubmissions(assignmentId);
        return new SubmissionPageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    /* ── 学生维度 ── */

    public List<AssignmentResponse> studentListAssignments(UUID studentId, UUID courseId) {
        requireNotNull(studentId, "学生不能为空。");
        requireCourse(courseId);
        if (!curriculumRepository.studentAuthorizedForCourse(studentId, courseId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。");
        }
        return repository.listAssignments(courseId, "PUBLISHED", 100, 0)
                .stream().map(this::toResponse).toList();
    }

    /**
     * 学生提交作业。
     *
     * <p>标注 {@code @Transactional} 是为了让「写入提交记录」与「追加学习轨迹事件」
     * 落在同一事务：否则提交已落库、事件写入失败时会返回 500，而学生实际上提交成功了
     * —— 既误导用户，也让学习轨迹静默缺失。
     */
    @Transactional
    public SubmissionResponse studentSubmit(
            UUID studentId, UUID assignmentId, SubmissionUpsertRequest request) {
        requireNotNull(studentId, "学生不能为空。");
        AssignmentRecord assignment = requireAssignment(assignmentId);
        if (!curriculumRepository.studentAuthorizedForCourse(studentId, assignment.courseId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。");
        }
        if (!"PUBLISHED".equals(assignment.status())) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "该作业当前不可提交。");
        }
        requireSafeFileUrl(request == null ? null : request.fileUrl());
        String status = "SUBMITTED";
        if (assignment.deadline() != null && assignment.deadline().isBefore(OffsetDateTime.now())) {
            status = "LATE";
        }
        SubmissionRecord saved = repository.upsertSubmission(assignmentId, studentId, request, status);
        // 学习轨迹：只记录真实发生的行为（重复提交同样是一次真实提交）
        learningEventRepository.record(studentId, LearningEventType.ASSIGNMENT_SUBMITTED, assignmentId);
        return toResponse(saved);
    }

    public SubmissionResponse studentGetSubmission(UUID studentId, UUID assignmentId) {
        requireNotNull(studentId, "学生不能为空。");
        AssignmentRecord assignment = requireAssignment(assignmentId);
        if (!curriculumRepository.studentAuthorizedForCourse(studentId, assignment.courseId())) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。");
        }
        return repository.findSubmission(assignmentId, studentId)
                .map(this::toResponse)
                .orElse(null);
    }

    /* ── 校验辅助 ── */

    private AssignmentRecord ensureTeacherOwnsAssignment(UUID teacherId, UUID assignmentId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
        AssignmentRecord assignment = requireAssignment(assignmentId);
        ensureTeacherOwnsCourse(teacherId, assignment.courseId());
        return assignment;
    }

    private void ensureTeacherOwnsCourse(UUID teacherId, UUID courseId) {
        requireCourse(courseId);
        if (!courseRepository.teacherOwnsCourse(courseId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能管理本人课程。");
        }
    }

    private AssignmentRecord requireAssignment(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "作业不能为空。");
        }
        return repository.findAssignmentById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "作业不存在。"));
    }

    private void requireCourse(UUID courseId) {
        if (courseId == null || courseRepository.findCourseById(courseId).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "课程不存在。");
        }
    }

    private static void requireTitle(AssignmentUpsertRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "作业名称不能为空。");
        }
    }

    /**
     * 提交文件链接白名单：只放行 http/https 绝对地址（不含账号信息）与站内相对路径，
     * 拒绝 javascript: / data: / file: / 协议相对地址（//host）与 .. 穿越 —— 该字段会原样下发展示。
     */
    private static void requireSafeFileUrl(String raw) {
        if (raw == null || raw.isBlank()) {
            return;
        }
        String value = raw.trim();
        if (value.length() > MAX_FILE_URL_LENGTH) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "文件链接过长（限 2048 字符内）。");
        }
        if (value.startsWith("/")) {
            if (value.startsWith("//") || value.contains("..")
                    || !SITE_RELATIVE_FILE_URL.matcher(value).matches()) {
                throw new ApiException(HttpStatus.BAD_REQUEST,
                        "文件链接的相对路径不合法（不得包含 .. 或指向站外地址）。");
            }
            return;
        }
        URI uri;
        try {
            uri = new URI(value);
        } catch (URISyntaxException exception) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "文件链接格式不正确。");
        }
        String scheme = uri.getScheme() == null ? "" : uri.getScheme().toLowerCase(Locale.ROOT);
        boolean webAbsolute = ("http".equals(scheme) || "https".equals(scheme))
                && uri.getRawAuthority() != null && !uri.getRawAuthority().isBlank()
                && uri.getUserInfo() == null;
        if (!webAbsolute) {
            throw new ApiException(HttpStatus.BAD_REQUEST,
                    "文件链接仅支持 http/https 绝对地址或站内相对路径。");
        }
    }

    private static void requireNotNull(UUID value, String message) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private AssignmentResponse toResponse(AssignmentRecord record) {
        return new AssignmentResponse(
                record.id(), record.courseId(), record.chapterId(), record.templateId(),
                record.title(), record.type(), record.description(), record.totalScore(),
                record.deadline(), record.status(), record.createdBy(),
                record.createdAt(), record.updatedAt(), record.submissionCount());
    }

    private SubmissionResponse toResponse(SubmissionRecord record) {
        return new SubmissionResponse(
                record.id(), record.assignmentId(), record.studentId(), record.studentName(),
                record.content(), record.fileUrl(), record.status(), record.submittedAt(),
                record.gradedBy(), record.score(), record.feedback(), record.gradedAt());
    }
}