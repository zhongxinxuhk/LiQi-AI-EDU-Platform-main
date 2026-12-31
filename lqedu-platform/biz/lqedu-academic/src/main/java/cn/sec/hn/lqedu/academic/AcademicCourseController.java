package cn.sec.hn.lqedu.academic;

import org.springframework.http.ResponseEntity;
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
import java.util.Map;
import java.util.UUID;

@RestController
@RequestMapping("/api/admin/academic")
public class AcademicCourseController {

    private final AcademicCourseService courseService;

    public AcademicCourseController(AcademicCourseService courseService) {
        this.courseService = courseService;
    }

    @GetMapping("/courses")
    public AcademicCourseService.CoursePageResponse listCourses(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String semester,
            @RequestParam(required = false) String status,
            @RequestParam(required = false) UUID teacherId,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return courseService.listCourses(q, semester, status, teacherId, page, pageSize);
    }

    @PostMapping("/courses")
    public AcademicCourseService.CourseResponse createCourse(@RequestBody AcademicCourseService.CourseUpsertRequest request) {
        return courseService.createCourse(request);
    }

    @GetMapping("/courses/{id}")
    public AcademicCourseService.CourseDetailResponse getCourseDetail(@PathVariable UUID id) {
        return courseService.getCourseDetail(id);
    }

    @PutMapping("/courses/{id}")
    public AcademicCourseService.CourseResponse updateCourse(
            @PathVariable UUID id,
            @RequestBody AcademicCourseService.CourseUpsertRequest request
    ) {
        return courseService.updateCourse(id, request);
    }

    @DeleteMapping("/courses/{id}")
    public ResponseEntity<Void> deleteCourse(@PathVariable UUID id) {
        courseService.deleteCourse(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/courses/{courseId}/chapters")
    public List<AcademicCourseRepository.ChapterRow> listChapters(@PathVariable UUID courseId) {
        return courseService.listChapters(courseId);
    }

    @PostMapping("/courses/{courseId}/chapters")
    public AcademicCourseRepository.ChapterRow createChapter(
            @PathVariable UUID courseId,
            @RequestBody AcademicCourseService.ChapterUpsertRequest request
    ) {
        return courseService.createChapter(courseId, request);
    }

    @PutMapping("/courses/{courseId}/chapters/{chapterId}")
    public AcademicCourseRepository.ChapterRow updateChapter(
            @PathVariable UUID courseId,
            @PathVariable UUID chapterId,
            @RequestBody AcademicCourseService.ChapterUpsertRequest request
    ) {
        return courseService.updateChapter(courseId, chapterId, request);
    }

    @DeleteMapping("/courses/{courseId}/chapters/{chapterId}")
    public ResponseEntity<Void> deleteChapter(@PathVariable UUID courseId, @PathVariable UUID chapterId) {
        courseService.deleteChapter(courseId, chapterId);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/schedules")
    public List<AcademicCourseRepository.ScheduleRow> listSchedules(
            @RequestParam(required = false) UUID courseId,
            @RequestParam(required = false) UUID classId,
            @RequestParam(required = false) UUID teacherId,
            @RequestParam(required = false) UUID studentId,
            @RequestParam(required = false) String semester
    ) {
        return courseService.listSchedules(courseId, classId, teacherId, studentId, semester);
    }

    @PostMapping("/schedules")
    public AcademicCourseRepository.ScheduleRow createSchedule(@RequestBody AcademicCourseService.ScheduleCreateRequest request) {
        return courseService.createSchedule(request);
    }

    @DeleteMapping("/schedules/{id}")
    public ResponseEntity<Void> deleteSchedule(@PathVariable UUID id) {
        courseService.deleteSchedule(id);
        return ResponseEntity.noContent().build();
    }

    @GetMapping("/students/{studentId}/classes")
    public List<AcademicCourseRepository.StudentClassSummary> listStudentClasses(@PathVariable UUID studentId) {
        return courseService.listStudentClasses(studentId);
    }

    @GetMapping("/students/{studentId}/can-access-course")
    public Map<String, Object> canStudentAccessCourse(
            @PathVariable UUID studentId,
            @RequestParam String courseCode
    ) {
        boolean authorized = courseService.canStudentAccessCourse(studentId, courseCode);
        return Map.of("studentId", studentId, "courseCode", courseCode, "authorized", authorized);
    }
}
