package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import cn.sec.hn.lqedu.auth.ActorUserId;
import org.springframework.web.bind.annotation.DeleteMapping;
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
public class CourseController {
    private final CourseService service;

    public CourseController(CourseService service) {
        this.service = service;
    }

    @GetMapping("/courses")
    @RequireAnyRole("admin")
    public CoursePageResponse listCourses(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listCourses(q, status, page, pageSize);
    }

    @PostMapping("/courses")
    @RequireAnyRole("admin")
    public CourseResponse createCourse(
            @RequestBody CourseUpsertRequest request,
            @ActorUserId UUID actorUserId
    ) {
        return service.createCourse(request, actorUserId);
    }

    @GetMapping("/courses/{id}")
    @RequireAnyRole("admin")
    public CourseResponse getCourse(@PathVariable UUID id) {
        return service.getCourse(id);
    }

    @PutMapping("/courses/{id}")
    @RequireAnyRole("admin")
    public CourseResponse updateCourse(@PathVariable UUID id, @RequestBody CourseUpsertRequest request) {
        return service.updateCourse(id, request);
    }

    @PostMapping("/courses/{id}/archive")
    @RequireAnyRole("admin")
    public CourseResponse archiveCourse(@PathVariable UUID id) {
        return service.archiveCourse(id);
    }

    @PostMapping("/courses/{id}/teachers")
    @RequireAnyRole("admin")
    public CourseResponse addTeachers(@PathVariable UUID id, @RequestBody CourseTeacherUpdateRequest request) {
        return service.addTeachers(id, request);
    }

    @DeleteMapping("/courses/{id}/teachers/{userId}")
    @RequireAnyRole("admin")
    public CourseResponse removeTeacher(@PathVariable UUID id, @PathVariable UUID userId) {
        return service.removeTeacher(id, userId);
    }

    @PostMapping("/courses/{id}/classes")
    @RequireAnyRole("admin")
    public CourseResponse addClasses(@PathVariable UUID id, @RequestBody CourseClassUpdateRequest request) {
        return service.addClasses(id, request);
    }

    @DeleteMapping("/courses/{id}/classes/{classId}")
    @RequireAnyRole("admin")
    public CourseResponse removeClass(@PathVariable UUID id, @PathVariable UUID classId) {
        return service.removeClass(id, classId);
    }

    @GetMapping("/classes/{classId}/courses")
    @RequireAnyRole("admin")
    public List<CourseResponse> listCoursesByClass(@PathVariable UUID classId) {
        return service.listCoursesByClass(classId);
    }

    @GetMapping("/teachers/{teacherId}/courses")
    @RequireSelfOrAdmin("teacherId")
    public List<CourseResponse> listTeacherCourses(@PathVariable UUID teacherId) {
        return service.listTeacherCourses(teacherId);
    }

    @GetMapping("/teachers/{teacherId}/courses/{courseId}")
    @RequireSelfOrAdmin("teacherId")
    public CourseResponse getTeacherCourse(@PathVariable UUID teacherId, @PathVariable UUID courseId) {
        return service.getTeacherCourse(teacherId, courseId);
    }

    @PutMapping("/teachers/{teacherId}/courses/{courseId}")
    @RequireSelfOrAdmin("teacherId")
    public CourseResponse updateTeacherCourse(
            @PathVariable UUID teacherId,
            @PathVariable UUID courseId,
            @RequestBody CourseUpsertRequest request
    ) {
        return service.updateTeacherCourse(teacherId, courseId, request);
    }

    @PostMapping("/teachers/{teacherId}/courses/{courseId}/classes")
    @RequireSelfOrAdmin("teacherId")
    public CourseResponse addClassToTeacherCourse(
            @PathVariable UUID teacherId,
            @PathVariable UUID courseId,
            @RequestBody CourseClassUpdateRequest request
    ) {
        return service.addClassToTeacherCourse(teacherId, courseId, request);
    }

    @DeleteMapping("/teachers/{teacherId}/courses/{courseId}/classes/{classId}")
    @RequireSelfOrAdmin("teacherId")
    public CourseResponse removeClassFromTeacherCourse(
            @PathVariable UUID teacherId,
            @PathVariable UUID courseId,
            @PathVariable UUID classId
    ) {
        return service.removeClassFromTeacherCourse(teacherId, courseId, classId);
    }

    @GetMapping("/students/{studentId}/courses")
    @RequireSelfOrAdmin("studentId")
    public List<CourseResponse> listStudentCourses(@PathVariable UUID studentId) {
        return service.listStudentCourses(studentId);
    }
}
