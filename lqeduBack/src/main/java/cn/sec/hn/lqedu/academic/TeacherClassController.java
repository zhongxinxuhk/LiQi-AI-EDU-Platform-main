package cn.sec.hn.lqedu.academic;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.DeleteMapping;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.PostMapping;
import org.springframework.web.bind.annotation.RequestBody;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 教师视角的班级与学生管理接口。
 * 所有接口均校验教师对班级的归属，非本人负责班级返回 403。
 */
@RestController
@RequestMapping("/api/admin/teachers/{teacherId}/classes")
@RequireSelfOrAdmin("teacherId")
public class TeacherClassController {
    private final AcademicService service;

    public TeacherClassController(AcademicService service) {
        this.service = service;
    }

    @GetMapping("/{classId}")
    public ClassResponse getClass(@PathVariable UUID teacherId, @PathVariable UUID classId) {
        return service.getTeacherClass(teacherId, classId);
    }

    @GetMapping("/{classId}/students")
    public ClassStudentPageResponse listStudents(
            @PathVariable UUID teacherId,
            @PathVariable UUID classId,
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listTeacherClassStudents(teacherId, classId, q, status, page, pageSize);
    }

    @PostMapping("/{classId}/students")
    public ClassResponse inviteStudents(
            @PathVariable UUID teacherId,
            @PathVariable UUID classId,
            @RequestBody ClassMembersUpdateRequest request
    ) {
        return service.inviteStudentsToTeacherClass(teacherId, classId, request);
    }

    @DeleteMapping("/{classId}/students/{studentId}")
    public ClassResponse removeStudent(
            @PathVariable UUID teacherId,
            @PathVariable UUID classId,
            @PathVariable UUID studentId
    ) {
        return service.removeStudentFromTeacherClass(teacherId, classId, studentId);
    }
}
