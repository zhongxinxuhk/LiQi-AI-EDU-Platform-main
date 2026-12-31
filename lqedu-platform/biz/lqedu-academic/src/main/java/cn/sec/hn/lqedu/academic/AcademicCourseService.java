package cn.sec.hn.lqedu.academic;

import cn.sec.hn.lqedu.common.error.ApiException;
import org.springframework.dao.DuplicateKeyException;
import org.springframework.http.HttpStatus;
import org.springframework.stereotype.Service;
import org.springframework.transaction.annotation.Transactional;

import java.math.BigDecimal;
import java.time.Instant;
import java.util.List;
import java.util.UUID;

@Service
public class AcademicCourseService {

    public record CourseUpsertRequest(
            String code,
            String title,
            String semester,
            BigDecimal credits,
            Integer hours,
            String description,
            UUID teacherId,
            String status,
            List<UUID> classIds
    ) {}

    public record CourseResponse(
            UUID id,
            String code,
            String title,
            String semester,
            BigDecimal credits,
            int hours,
            String description,
            UUID teacherId,
            String status,
            long chapterCount,
            long classCount,
            List<UUID> classIds,
            Instant updatedAt
    ) {}

    public record CourseDetailResponse(
            CourseResponse course,
            List<AcademicCourseRepository.ChapterRow> chapters,
            List<AcademicCourseRepository.ScheduleRow> schedules
    ) {}

    public record CoursePageResponse(
            List<CourseResponse> items,
            long total,
            int page,
            int pageSize
    ) {}

    public record ChapterUpsertRequest(
            Integer sortOrder,
            String title,
            String summary,
            String labTemplateId,
            String resourceUrl
    ) {}

    public record ScheduleCreateRequest(
            UUID courseId,
            UUID classId,
            UUID teacherId,
            Integer weekday,
            Integer slotIndex,
            Integer startWeek,
            Integer endWeek,
            String room,
            String semester
    ) {}

    private final AcademicCourseRepository repository;

    public AcademicCourseService(AcademicCourseRepository repository) {
        this.repository = repository;
    }

    public CoursePageResponse listCourses(String q, String semester, String status, UUID teacherId, int page, int pageSize) {
        int normalizedPage = Math.max(page, 1);
        int normalizedSize = Math.min(Math.max(pageSize, 1), 100);
        int offset = (normalizedPage - 1) * normalizedSize;
        List<CourseResponse> items = repository.listCourses(q, semester, status, teacherId, normalizedSize, offset).stream()
                .map(row -> toCourseResponse(row, repository.listCourseClassIds(row.id())))
                .toList();
        long total = repository.countCourses(q, semester, status, teacherId);
        return new CoursePageResponse(items, total, normalizedPage, normalizedSize);
    }

    public CourseDetailResponse getCourseDetail(UUID id) {
        AcademicCourseRepository.CourseRow row = repository.findCourseById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
        List<UUID> classIds = repository.listCourseClassIds(id);
        return new CourseDetailResponse(
                toCourseResponse(row, classIds),
                repository.listChapters(id),
                repository.listSchedules(id, null, null, null, null)
        );
    }

    @Transactional
    public CourseResponse createCourse(CourseUpsertRequest request) {
        String code = requireText(request == null ? null : request.code(), "课程代码不能为空。");
        String title = requireText(request.title(), "课程名称不能为空。");
        String semester = cleanOrDefault(request.semester(), "2026-Autumn");
        BigDecimal credits = request.credits() == null ? BigDecimal.valueOf(3.0) : request.credits();
        int hours = request.hours() == null ? 48 : Math.max(1, request.hours());
        String status = normalizeCourseStatus(request.status());
        try {
            UUID id = repository.insertCourse(code, title, semester, credits, hours, clean(request.description()), request.teacherId(), status);
            if (request.classIds() != null) {
                repository.replaceCourseClasses(id, request.classIds());
            }
            return repository.findCourseById(id)
                    .map(row -> toCourseResponse(row, repository.listCourseClassIds(id)))
                    .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "创建课程失败。"));
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "课程代码已存在：" + code);
        }
    }

    @Transactional
    public CourseResponse updateCourse(UUID id, CourseUpsertRequest request) {
        AcademicCourseRepository.CourseRow existing = repository.findCourseById(id)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
        String code = cleanOrDefault(request == null ? null : request.code(), existing.code());
        String title = cleanOrDefault(request == null ? null : request.title(), existing.title());
        String semester = cleanOrDefault(request == null ? null : request.semester(), existing.semester());
        BigDecimal credits = (request == null || request.credits() == null) ? existing.credits() : request.credits();
        int hours = (request == null || request.hours() == null) ? existing.hours() : Math.max(1, request.hours());
        String description = (request == null || request.description() == null) ? existing.description() : clean(request.description());
        UUID teacherId = (request == null || request.teacherId() == null) ? existing.teacherId() : request.teacherId();
        String status = (request == null || request.status() == null) ? existing.status() : normalizeCourseStatus(request.status());

        try {
            repository.updateCourse(id, code, title, semester, credits, hours, description, teacherId, status);
            if (request != null && request.classIds() != null) {
                repository.replaceCourseClasses(id, request.classIds());
            }
            return repository.findCourseById(id)
                    .map(row -> toCourseResponse(row, repository.listCourseClassIds(id)))
                    .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
        } catch (DuplicateKeyException ignored) {
            throw new ApiException(HttpStatus.CONFLICT, "课程代码已存在：" + code);
        }
    }

    public void deleteCourse(UUID id) {
        if (repository.deleteCourse(id) == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "课程不存在。");
        }
    }

    public List<AcademicCourseRepository.ChapterRow> listChapters(UUID courseId) {
        ensureCourseExists(courseId);
        return repository.listChapters(courseId);
    }

    public AcademicCourseRepository.ChapterRow createChapter(UUID courseId, ChapterUpsertRequest request) {
        ensureCourseExists(courseId);
        String title = requireText(request == null ? null : request.title(), "章节标题不能为空。");
        int sortOrder = request.sortOrder() == null ? repository.listChapters(courseId).size() + 1 : Math.max(1, request.sortOrder());
        return repository.insertChapter(courseId, sortOrder, title, clean(request.summary()), clean(request.labTemplateId()), clean(request.resourceUrl()));
    }

    public AcademicCourseRepository.ChapterRow updateChapter(UUID courseId, UUID chapterId, ChapterUpsertRequest request) {
        ensureCourseExists(courseId);
        String title = requireText(request == null ? null : request.title(), "章节标题不能为空。");
        int sortOrder = request.sortOrder() == null ? 1 : Math.max(1, request.sortOrder());
        return repository.updateChapter(courseId, chapterId, sortOrder, title, clean(request.summary()), clean(request.labTemplateId()), clean(request.resourceUrl()))
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程章节不存在。"));
    }

    public void deleteChapter(UUID courseId, UUID chapterId) {
        if (repository.deleteChapter(courseId, chapterId) == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "课程章节不存在。");
        }
    }

    public List<AcademicCourseRepository.ScheduleRow> listSchedules(UUID courseId, UUID classId, UUID teacherId, UUID studentId, String semester) {
        return repository.listSchedules(courseId, classId, teacherId, studentId, semester);
    }

    public AcademicCourseRepository.ScheduleRow createSchedule(ScheduleCreateRequest request) {
        if (request == null || request.courseId() == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "必须指定排课课程。");
        }
        AcademicCourseRepository.CourseRow course = ensureCourseExists(request.courseId());
        int weekday = request.weekday() == null ? 0 : request.weekday();
        int slotIndex = request.slotIndex() == null ? -1 : request.slotIndex();
        if (weekday < 1 || weekday > 7) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "星期（weekday）须在 1 ~ 7 之间。");
        }
        if (slotIndex < 0 || slotIndex > 4) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "节次（slotIndex）须在 0 ~ 4 之间。");
        }
        int startWeek = request.startWeek() == null ? 1 : Math.max(1, request.startWeek());
        int endWeek = request.endWeek() == null ? 16 : Math.max(startWeek, request.endWeek());
        String room = requireText(request.room(), "教室或实验室地点不能为空。");
        String semester = cleanOrDefault(request.semester(), course.semester());

        if (repository.hasClassScheduleConflict(request.classId(), semester, weekday, slotIndex, startWeek, endWeek)) {
            throw new ApiException(HttpStatus.CONFLICT, "该班级在指定周次、星期与节次已有排课冲突。");
        }

        UUID teacherId = request.teacherId() != null ? request.teacherId() : course.teacherId();
        UUID scheduleId = repository.insertSchedule(request.courseId(), request.classId(), teacherId, weekday, slotIndex, startWeek, endWeek, room, semester);
        return repository.listSchedules(request.courseId(), request.classId(), null, null, semester).stream()
                .filter(s -> s.id().equals(scheduleId))
                .findFirst()
                .orElseThrow(() -> new ApiException(HttpStatus.INTERNAL_SERVER_ERROR, "创建排课失败。"));
    }

    public void deleteSchedule(UUID id) {
        if (repository.deleteSchedule(id) == 0) {
            throw new ApiException(HttpStatus.NOT_FOUND, "排课记录不存在。");
        }
    }

    public List<AcademicCourseRepository.StudentClassSummary> listStudentClasses(UUID studentId) {
        return repository.listClassesByStudent(studentId);
    }

    public boolean canStudentAccessCourse(UUID studentId, String courseCode) {
        String code = clean(courseCode);
        if (studentId == null || code == null) {
            return false;
        }
        return repository.canStudentAccessCourse(studentId, code);
    }

    private AcademicCourseRepository.CourseRow ensureCourseExists(UUID courseId) {
        return repository.findCourseById(courseId)
                .orElseThrow(() -> new ApiException(HttpStatus.NOT_FOUND, "课程不存在。"));
    }

    private CourseResponse toCourseResponse(AcademicCourseRepository.CourseRow r, List<UUID> classIds) {
        return new CourseResponse(
                r.id(), r.code(), r.title(), r.semester(), r.credits(), r.hours(),
                r.description(), r.teacherId(), r.status(), r.chapterCount(), r.classCount(), classIds, r.updatedAt()
        );
    }

    private String normalizeCourseStatus(String status) {
        String s = clean(status);
        if (s == null) return "PUBLISHED";
        String upper = s.toUpperCase();
        if (!List.of("DRAFT", "PUBLISHED", "ARCHIVED").contains(upper)) {
            throw new ApiException(HttpStatus.BAD_REQUEST, "课程状态仅支持 DRAFT / PUBLISHED / ARCHIVED。");
        }
        return upper;
    }

    private String requireText(String value, String message) {
        String cleaned = clean(value);
        if (cleaned == null) {
            throw new ApiException(HttpStatus.BAD_REQUEST, message);
        }
        return cleaned;
    }

    private String clean(String value) {
        if (value == null) return null;
        String t = value.trim();
        return t.isEmpty() ? null : t;
    }

    private String cleanOrDefault(String value, String fallback) {
        String c = clean(value);
        return c == null ? fallback : c;
    }
}
