package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;

@Service
public class CourseCurriculumService {
    private final CourseCurriculumRepository repository;
    private final CourseRepository courseRepository;

    public CourseCurriculumService(CourseCurriculumRepository repository, CourseRepository courseRepository) {
        this.repository = repository;
        this.courseRepository = courseRepository;
    }

    /* ── 章节树 ── */

    public List<CourseChapterResponse> getChapterTree(UUID courseId) {
        requireCourse(courseId);
        List<CourseChapterRecord> records = repository.listChapters(courseId);
        return buildTree(records, false);
    }

    public CourseChapterResponse createChapter(UUID courseId, CourseChapterUpsertRequest request) {
        requireCourse(courseId);
        requireTitle(request);
        requireParentInCourse(request.parentId(), courseId);
        return toResponse(repository.createChapter(courseId, request));
    }

    public CourseChapterResponse updateChapter(UUID chapterId, CourseChapterUpsertRequest request) {
        requireTitle(request);
        CourseChapterRecord current = requireChapter(chapterId);
        requireParentInCourse(request.parentId(), current.courseId());
        return repository.updateChapter(chapterId, request)
                .map(record -> toResponse(record))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "章节不存在。"));
    }

    public CourseChapterResponse archiveChapter(UUID chapterId) {
        requireChapter(chapterId);
        if (repository.hasActiveChildChapters(chapterId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "请先归档或删除子章节。");
        }
        return repository.updateChapterStatus(chapterId, "ARCHIVED")
                .map(record -> toResponse(record))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "章节不存在。"));
    }

    /* ── 资源 ── */

    public CourseResourcePageResponse listResources(
            UUID chapterId, String query, String type, int page, int pageSize) {
        requireChapter(chapterId);
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<CourseResourceResponse> items = repository
                .listResources(chapterId, clean(query), clean(type), normalizedPageSize, offset)
                .stream().map(this::toResponse).toList();
        long total = repository.countResources(chapterId, clean(query), clean(type));
        return new CourseResourcePageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public CourseResourceResponse createResource(
            UUID chapterId, CourseResourceUpsertRequest request, UUID operatorId) {
        CourseChapterRecord chapter = requireChapter(chapterId);
        requireTitle(request);
        return toResponse(repository.createResource(chapterId, chapter.courseId(), request, operatorId));
    }

    public CourseResourceResponse archiveResource(UUID resourceId) {
        requireResource(resourceId);
        return repository.updateResourceStatus(resourceId, "ARCHIVED")
                .map(record -> toResponse(record))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "资源不存在。"));
    }

    /* ── 教师维度（本人课程） ── */

    public List<CourseChapterResponse> getTeacherChapterTree(UUID teacherId, UUID courseId) {
        requireTeacherId(teacherId);
        ensureTeacherOwnsCourse(courseId, teacherId);
        return getChapterTree(courseId);
    }

    public CourseChapterResponse teacherCreateChapter(
            UUID teacherId, UUID courseId, CourseChapterUpsertRequest request) {
        requireTeacherId(teacherId);
        ensureTeacherOwnsCourse(courseId, teacherId);
        return createChapter(courseId, request);
    }

    public CourseChapterResponse teacherUpdateChapter(
            UUID teacherId, UUID chapterId, CourseChapterUpsertRequest request) {
        ensureTeacherOwnsChapter(teacherId, chapterId);
        return updateChapter(chapterId, request);
    }

    public CourseChapterResponse teacherArchiveChapter(UUID teacherId, UUID chapterId) {
        ensureTeacherOwnsChapter(teacherId, chapterId);
        return archiveChapter(chapterId);
    }

    public CourseResourcePageResponse teacherListResources(
            UUID teacherId, UUID chapterId, String query, String type, int page, int pageSize) {
        ensureTeacherOwnsChapter(teacherId, chapterId);
        return listResources(chapterId, query, type, page, pageSize);
    }

    public CourseResourceResponse teacherCreateResource(
            UUID teacherId, UUID chapterId, CourseResourceUpsertRequest request) {
        ensureTeacherOwnsChapter(teacherId, chapterId);
        return createResource(chapterId, request, teacherId);
    }

    public CourseResourceResponse teacherArchiveResource(UUID teacherId, UUID resourceId) {
        CourseResourceRecord resource = requireResource(resourceId);
        ensureTeacherOwnsCourse(resource.courseId(), teacherId);
        return archiveResource(resourceId);
    }

    /* ── 学生维度（所属班级授权课程） ── */

    public List<CourseChapterResponse> getStudentCurriculum(UUID studentId, UUID courseId) {
        requireNotNull(studentId, "学生不能为空。");
        requireCourse(courseId);
        if (!repository.studentAuthorizedForCourse(studentId, courseId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "该课程未对您开放。");
        }
        List<CourseChapterRecord> records = repository.listChapters(courseId);
        List<CourseChapterResponse> tree = buildTree(records, true);
        fillStudentResources(tree);
        return tree;
    }

    private void fillStudentResources(List<CourseChapterResponse> tree) {
        for (CourseChapterResponse node : tree) {
            List<CourseResourceResponse> resources = repository
                    .listResources(node.id(), null, null, 100, 0)
                    .stream().map(this::toResponse).toList();
            node.resources().clear();
            node.resources().addAll(resources);
            fillStudentResources(node.children());
        }
    }

    private List<CourseChapterResponse> buildTree(List<CourseChapterRecord> records, boolean withResources) {
        Map<UUID, CourseChapterResponse> nodes = new LinkedHashMap<>();
        List<CourseChapterResponse> roots = new ArrayList<>();
        for (CourseChapterRecord record : records) {
            List<CourseResourceResponse> resources = withResources ? new ArrayList<>() : List.of();
            nodes.put(record.id(), new CourseChapterResponse(
                    record.id(), record.courseId(), record.parentId(), record.title(),
                    record.description(), record.sortOrder(), record.status(),
                    record.resourceCount(), new ArrayList<>(), resources));
        }
        for (CourseChapterRecord record : records) {
            CourseChapterResponse node = nodes.get(record.id());
            if (record.parentId() != null && nodes.containsKey(record.parentId())) {
                nodes.get(record.parentId()).children().add(node);
            } else {
                roots.add(node);
            }
        }
        return roots;
    }

    /* ── 校验辅助 ── */

    private void ensureTeacherOwnsChapter(UUID teacherId, UUID chapterId) {
        requireTeacherId(teacherId);
        CourseChapterRecord chapter = requireChapter(chapterId);
        ensureTeacherOwnsCourse(chapter.courseId(), teacherId);
    }

    private void ensureTeacherOwnsCourse(UUID courseId, UUID teacherId) {
        requireCourse(courseId);
        if (!courseRepository.teacherOwnsCourse(courseId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能管理本人课程。");
        }
    }

    private void requireParentInCourse(UUID parentId, UUID courseId) {
        if (parentId == null) {
            return;
        }
        CourseChapterRecord parent = requireChapter(parentId);
        if (!parent.courseId().equals(courseId)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "父章节不属于该课程。");
        }
    }

    private CourseChapterRecord requireChapter(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "章节不能为空。");
        }
        return repository.findChapterById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "章节不存在。"));
    }

    private CourseResourceRecord requireResource(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "资源不能为空。");
        }
        return repository.findResourceById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "资源不存在。"));
    }

    private void requireCourse(UUID courseId) {
        if (courseId == null || courseRepository.findCourseById(courseId).isEmpty()) {
            throw new ApiException(HttpStatus.NOT_FOUND, "课程不存在。");
        }
    }

    private static void requireTeacherId(UUID teacherId) {
        if (teacherId == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "教师不能为空。");
        }
    }

    private static void requireNotNull(UUID value, String message) {
        if (value == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
    }

    private static void requireTitle(CourseChapterUpsertRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "章节名称不能为空。");
        }
    }

    private static void requireTitle(CourseResourceUpsertRequest request) {
        if (request == null || request.title() == null || request.title().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "资源名称不能为空。");
        }
    }

    private static String clean(String value) {
        if (value == null || value.isBlank()) {
            return null;
        }
        return value.trim();
    }

    private CourseChapterResponse toResponse(CourseChapterRecord record) {
        return new CourseChapterResponse(
                record.id(), record.courseId(), record.parentId(), record.title(),
                record.description(), record.sortOrder(), record.status(),
                record.resourceCount(), new ArrayList<>(), List.of());
    }

    private CourseResourceResponse toResponse(CourseResourceRecord record) {
        return new CourseResourceResponse(
                record.id(), record.groupId(), record.courseId(), record.chapterId(),
                record.title(), record.type(), record.fileName(), record.mimeType(),
                record.sizeBytes(), record.url(), record.version(), record.isLatest(),
                record.status(), record.createdBy(), record.createdAt());
    }
}