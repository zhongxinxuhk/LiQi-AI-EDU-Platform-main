package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.iam.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.util.LinkedHashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.stream.Collectors;

@Service
public class CourseService {
    /**
     * 维度课程列表（教师 / 学生 / 班级）单次返回上限：与管理端 pageSize clamp（100）、
     * Agent 运行记录上限同量级；超限按既有排序截断最旧（updated_at DESC），防无界响应。
     */
    private static final int COURSE_LIST_LIMIT = 100;

    private final CourseRepository repository;

    public CourseService(CourseRepository repository) {
        this.repository = repository;
    }

    public CoursePageResponse listCourses(String query, String status, int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedPageSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedPageSize;
        List<CourseResponse> items = repository.listCourses(clean(query), clean(status), normalizedPageSize, offset)
                .stream()
                .map(record -> toResponse(record))
                .toList();
        long total = repository.countCourses(clean(query), clean(status));
        return new CoursePageResponse(items, total, normalizedPage, normalizedPageSize);
    }

    public CourseResponse getCourse(UUID id) {
        CourseRecord record = requireCourse(id);
        return toResponse(record, true);
    }

    @Transactional
    public CourseResponse createCourse(CourseUpsertRequest request, UUID operatorId) {
        requireName(request);
        try {
            CourseRecord created = repository.createCourse(request, operatorId);
            bindTeachersIfPresent(created.id(), request.teacherIds());
            bindClassesIfPresent(created.id(), request.classIds());
            return toResponse(repository.findCourseById(created.id()).orElse(created), true);
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "课程编码已存在。");
        }
    }

    public CourseResponse updateCourse(UUID id, CourseUpsertRequest request) {
        requireName(request);
        try {
            CourseRecord updated = repository.updateCourse(id, request)
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
            return toResponse(updated);
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "课程编码已存在。");
        }
    }

    public CourseResponse archiveCourse(UUID id) {
        CourseRecord updated = repository.updateCourseStatus(id, "ARCHIVED")
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
        return toResponse(updated);
    }

    @Transactional
    public CourseResponse addTeachers(UUID courseId, CourseTeacherUpdateRequest request) {
        requireCourse(courseId);
        repository.addCourseTeachers(courseId, normalizeIds(request.userIds(), "教师列表不能为空。"));
        return getCourse(courseId);
    }

    public CourseResponse removeTeacher(UUID courseId, UUID userId) {
        requireCourse(courseId);
        repository.removeCourseTeacher(courseId, userId);
        return getCourse(courseId);
    }

    @Transactional
    public CourseResponse addClasses(UUID courseId, CourseClassUpdateRequest request) {
        requireCourse(courseId);
        repository.addCourseClasses(courseId, normalizeIds(request.classIds(), "班级列表不能为空。"));
        return getCourse(courseId);
    }

    public CourseResponse removeClass(UUID courseId, UUID classId) {
        requireCourse(courseId);
        repository.removeCourseClass(courseId, classId);
        return getCourse(courseId);
    }

    public List<CourseResponse> listTeacherCourses(UUID teacherId) {
        requireNotNull(teacherId, "教师不能为空。");
        return repository.listCoursesByTeacher(teacherId, COURSE_LIST_LIMIT).stream()
                .map(record -> toResponse(record))
                .toList();
    }

    public CourseResponse getTeacherCourse(UUID teacherId, UUID courseId) {
        requireNotNull(teacherId, "教师不能为空。");
        ensureTeacherOwnsCourse(courseId, teacherId);
        return toResponse(requireCourse(courseId), true);
    }

    public CourseResponse updateTeacherCourse(UUID teacherId, UUID courseId, CourseUpsertRequest request) {
        requireNotNull(teacherId, "教师不能为空。");
        ensureTeacherOwnsCourse(courseId, teacherId);
        return updateCourse(courseId, request);
    }

    @Transactional
    public CourseResponse addClassToTeacherCourse(UUID teacherId, UUID courseId, CourseClassUpdateRequest request) {
        requireNotNull(teacherId, "教师不能为空。");
        ensureTeacherOwnsCourse(courseId, teacherId);
        repository.addCourseClasses(courseId, normalizeIds(request.classIds(), "班级列表不能为空。"));
        return toResponse(requireCourse(courseId), true);
    }

    public CourseResponse removeClassFromTeacherCourse(UUID teacherId, UUID courseId, UUID classId) {
        requireNotNull(teacherId, "教师不能为空。");
        ensureTeacherOwnsCourse(courseId, teacherId);
        repository.removeCourseClass(courseId, classId);
        return toResponse(requireCourse(courseId), true);
    }

    public List<CourseResponse> listStudentCourses(UUID studentId) {
        requireNotNull(studentId, "学生不能为空。");
        List<CourseRecord> records = repository.listCoursesForStudent(studentId, COURSE_LIST_LIMIT);
        if (records.isEmpty()) {
            return List.of();
        }
        List<UUID> courseIds = records.stream().map(CourseRecord::id).distinct().toList();
        Map<UUID, List<CourseTeacherResponse>> teachersByCourse = repository.listTeachersByCourseIds(courseIds).stream()
                .collect(Collectors.groupingBy(CourseTeacherRecord::courseId, LinkedHashMap::new,
                        Collectors.mapping(CourseService::toTeacherResponse, Collectors.toList())));
        Map<UUID, List<CourseClassResponse>> classesByCourse = repository.listClassesByCourseIds(courseIds).stream()
                .collect(Collectors.groupingBy(CourseClassRecord::courseId, LinkedHashMap::new,
                        Collectors.mapping(CourseService::toClassResponse, Collectors.toList())));
        return records.stream()
                .map(record -> toResponse(record,
                        teachersByCourse.getOrDefault(record.id(), List.of()),
                        classesByCourse.getOrDefault(record.id(), List.of())))
                .toList();
    }

    public List<CourseResponse> listCoursesByClass(UUID classId) {
        requireNotNull(classId, "班级不能为空。");
        return repository.listCoursesByClass(classId, COURSE_LIST_LIMIT).stream()
                .map(record -> toResponse(record))
                .toList();
    }

    private CourseRecord requireCourse(UUID id) {
        if (id == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "课程不能为空。");
        }
        return repository.findCourseById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
    }

    private void ensureTeacherOwnsCourse(UUID courseId, UUID teacherId) {
        requireCourse(courseId);
        if (!repository.teacherOwnsCourse(courseId, teacherId)) {
            throw new ApiException(HttpStatus.FORBIDDEN, "教师只能管理本人课程。");
        }
    }

    private void bindTeachersIfPresent(UUID courseId, List<UUID> teacherIds) {
        if (teacherIds != null && !teacherIds.isEmpty()) {
            repository.addCourseTeachers(courseId, normalizeIds(teacherIds, "教师列表不能为空。"));
        }
    }

    private void bindClassesIfPresent(UUID courseId, List<UUID> classIds) {
        if (classIds != null && !classIds.isEmpty()) {
            repository.addCourseClasses(courseId, normalizeIds(classIds, "班级列表不能为空。"));
        }
    }

    private List<UUID> normalizeIds(List<UUID> ids, String message) {
        if (ids == null || ids.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        LinkedHashSet<UUID> normalized = new LinkedHashSet<>();
        for (UUID id : ids) {
            if (id != null) {
                normalized.add(id);
            }
        }
        if (normalized.isEmpty()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return List.copyOf(normalized);
    }

    private CourseResponse toResponse(CourseRecord record) {
        return toResponse(record, false);
    }

    private CourseResponse toResponse(CourseRecord record, boolean loadRelations) {
        if (!loadRelations) {
            return toResponse(record, List.of(), List.of());
        }
        List<CourseTeacherResponse> teachers = repository.listTeachersByCourse(record.id()).stream()
                .map(CourseService::toTeacherResponse)
                .toList();
        List<CourseClassResponse> classes = repository.listClassesByCourse(record.id()).stream()
                .map(CourseService::toClassResponse)
                .toList();
        return toResponse(record, teachers, classes);
    }

    private CourseResponse toResponse(CourseRecord record,
                                      List<CourseTeacherResponse> teachers,
                                      List<CourseClassResponse> classes) {
        return new CourseResponse(
                record.id(),
                record.schoolId(),
                record.code(),
                record.name(),
                record.description(),
                record.status(),
                record.createdBy(),
                record.createdAt(),
                record.updatedAt(),
                record.teacherCount(),
                record.classCount(),
                record.studentCount(),
                teachers,
                classes
        );
    }

    private static CourseTeacherResponse toTeacherResponse(CourseTeacherRecord teacher) {
        return new CourseTeacherResponse(teacher.teacherId(), teacher.teacherName(),
                teacher.roleLabel(), teacher.status());
    }

    private static CourseClassResponse toClassResponse(CourseClassRecord relation) {
        return new CourseClassResponse(relation.classId(), relation.status());
    }

    private static void requireName(CourseUpsertRequest request) {
        if (request == null || request.name() == null || request.name().isBlank()) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "课程名称不能为空。");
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
}