package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import cn.sec.hn.lqedu.auth.ActorUserId;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.PutMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.List;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin")
public class CourseCurriculumController {
    private final CourseCurriculumService service;

    public CourseCurriculumController(CourseCurriculumService service) {
        this.service = service;
    }

    /* ── 管理员维度 ── */

    @GetMapping("/courses/{courseId}/chapters")
    @RequireAnyRole("admin")
    public List<CourseChapterResponse> getChapterTree(@PathVariable UUID courseId) {
        return service.getChapterTree(courseId);
    }

    @PostMapping("/courses/{courseId}/chapters")
    @RequireAnyRole("admin")
    public CourseChapterResponse createChapter(
            @PathVariable UUID courseId, @RequestBody CourseChapterUpsertRequest request) {
        return service.createChapter(courseId, request);
    }

    @PutMapping("/chapters/{chapterId}")
    @RequireAnyRole("admin")
    public CourseChapterResponse updateChapter(
            @PathVariable UUID chapterId, @RequestBody CourseChapterUpsertRequest request) {
        return service.updateChapter(chapterId, request);
    }

    @PostMapping("/chapters/{chapterId}/archive")
    @RequireAnyRole("admin")
    public CourseChapterResponse archiveChapter(@PathVariable UUID chapterId) {
        return service.archiveChapter(chapterId);
    }

    @GetMapping("/chapters/{chapterId}/resources")
    @RequireAnyRole("admin")
    public CourseResourcePageResponse listResources(
            @PathVariable UUID chapterId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listResources(chapterId, q, type, page, pageSize);
    }

    @PostMapping("/chapters/{chapterId}/resources")
    @RequireAnyRole("admin")
    public CourseResourceResponse createResource(
            @PathVariable UUID chapterId,
            @RequestBody CourseResourceUpsertRequest request,
            @ActorUserId UUID actorUserId
    ) {
        return service.createResource(chapterId, request, actorUserId);
    }

    @PostMapping("/resources/{resourceId}/archive")
    @RequireAnyRole("admin")
    public CourseResourceResponse archiveResource(@PathVariable UUID resourceId) {
        return service.archiveResource(resourceId);
    }

    /* ── 教师维度（本人课程） ── */

    @GetMapping("/teachers/{teacherId}/courses/{courseId}/chapters")
    @RequireSelfOrAdmin("teacherId")
    public List<CourseChapterResponse> getTeacherChapterTree(
            @PathVariable UUID teacherId, @PathVariable UUID courseId) {
        return service.getTeacherChapterTree(teacherId, courseId);
    }

    @PostMapping("/teachers/{teacherId}/courses/{courseId}/chapters")
    @RequireSelfOrAdmin("teacherId")
    public CourseChapterResponse teacherCreateChapter(
            @PathVariable UUID teacherId,
            @PathVariable UUID courseId,
            @RequestBody CourseChapterUpsertRequest request
    ) {
        return service.teacherCreateChapter(teacherId, courseId, request);
    }

    @PutMapping("/teachers/{teacherId}/chapters/{chapterId}")
    @RequireSelfOrAdmin("teacherId")
    public CourseChapterResponse teacherUpdateChapter(
            @PathVariable UUID teacherId,
            @PathVariable UUID chapterId,
            @RequestBody CourseChapterUpsertRequest request
    ) {
        return service.teacherUpdateChapter(teacherId, chapterId, request);
    }

    @PostMapping("/teachers/{teacherId}/chapters/{chapterId}/archive")
    @RequireSelfOrAdmin("teacherId")
    public CourseChapterResponse teacherArchiveChapter(
            @PathVariable UUID teacherId, @PathVariable UUID chapterId) {
        return service.teacherArchiveChapter(teacherId, chapterId);
    }

    @GetMapping("/teachers/{teacherId}/chapters/{chapterId}/resources")
    @RequireSelfOrAdmin("teacherId")
    public CourseResourcePageResponse teacherListResources(
            @PathVariable UUID teacherId,
            @PathVariable UUID chapterId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String type,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.teacherListResources(teacherId, chapterId, q, type, page, pageSize);
    }

    @PostMapping("/teachers/{teacherId}/chapters/{chapterId}/resources")
    @RequireSelfOrAdmin("teacherId")
    public CourseResourceResponse teacherCreateResource(
            @PathVariable UUID teacherId,
            @PathVariable UUID chapterId,
            @RequestBody CourseResourceUpsertRequest request
    ) {
        return service.teacherCreateResource(teacherId, chapterId, request);
    }

    @PostMapping("/teachers/{teacherId}/resources/{resourceId}/archive")
    @RequireSelfOrAdmin("teacherId")
    public CourseResourceResponse teacherArchiveResource(
            @PathVariable UUID teacherId, @PathVariable UUID resourceId) {
        return service.teacherArchiveResource(teacherId, resourceId);
    }

    /* ── 学生维度（所属班级授权课程） ── */

    @GetMapping("/students/{studentId}/courses/{courseId}/curriculum")
    @RequireSelfOrAdmin("studentId")
    public List<CourseChapterResponse> getStudentCurriculum(
            @PathVariable UUID studentId, @PathVariable UUID courseId) {
        return service.getStudentCurriculum(studentId, courseId);
    }
}
