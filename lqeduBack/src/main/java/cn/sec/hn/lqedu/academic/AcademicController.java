package cn.sec.hn.lqedu.academic;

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
@RequestMapping("/api/admin/academic")
public class AcademicController {
    private final AcademicService service;

    public AcademicController(AcademicService service) {
        this.service = service;
    }

    @GetMapping("/classes")
    public ClassPageResponse listClasses(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listClasses(q, status, page, pageSize);
    }

    @PostMapping("/classes")
    public ClassResponse createClass(@RequestBody ClassUpsertRequest request) {
        return service.createClass(request);
    }

    @GetMapping("/classes/{id}")
    public ClassResponse getClass(@PathVariable UUID id) {
        return service.getClass(id);
    }

    @PutMapping("/classes/{id}")
    public ClassResponse updateClass(@PathVariable UUID id, @RequestBody ClassUpsertRequest request) {
        return service.updateClass(id, request);
    }

    @PostMapping("/classes/{id}/archive")
    public ClassResponse archiveClass(@PathVariable UUID id) {
        return service.archiveClass(id);
    }

    @PostMapping("/classes/{id}/students")
    public ClassResponse addStudents(@PathVariable UUID id, @RequestBody ClassMembersUpdateRequest request) {
        return service.inviteStudents(id, request);
    }

    @PostMapping("/classes/{id}/students/invitations")
    public ClassResponse inviteStudents(@PathVariable UUID id, @RequestBody ClassMembersUpdateRequest request) {
        return service.inviteStudents(id, request);
    }

    @DeleteMapping("/classes/{id}/students/{userId}")
    public ClassResponse removeStudent(@PathVariable UUID id, @PathVariable UUID userId) {
        return service.removeStudent(id, userId);
    }

    @PostMapping("/classes/{id}/teachers")
    public ClassResponse addTeachers(@PathVariable UUID id, @RequestBody ClassMembersUpdateRequest request) {
        return service.addTeachers(id, request);
    }

    @DeleteMapping("/classes/{id}/teachers/{userId}")
    public ClassResponse removeTeacher(@PathVariable UUID id, @PathVariable UUID userId) {
        return service.removeTeacher(id, userId);
    }

    @GetMapping("/teachers/{teacherId}/classes")
    public List<ClassResponse> listTeacherClasses(@PathVariable UUID teacherId) {
        return service.listTeacherClasses(teacherId);
    }

    @GetMapping("/students/search")
    public List<StudentSearchResponse> searchStudents(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID classId,
            @RequestParam(defaultValue = "20") int limit
    ) {
        return service.searchStudents(q, classId, limit);
    }

    @PostMapping("/classes/join")
    public ClassMembershipResponse joinClassByCode(@RequestBody ClassJoinRequest request) {
        return service.joinClassByCode(request);
    }

    @PostMapping("/classes/{id}/students/{studentId}/accept-invitation")
    public ClassMembershipResponse acceptInvitation(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.acceptInvitation(id, studentId, request);
    }

    @PostMapping("/classes/{id}/students/{studentId}/reject-invitation")
    public ClassMembershipResponse rejectInvitation(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.rejectInvitation(id, studentId, request);
    }

    @PostMapping("/classes/{id}/students/{studentId}/approve-join")
    public ClassMembershipResponse approveJoinRequest(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.approveJoinRequest(id, studentId, request);
    }

    @PostMapping("/classes/{id}/students/{studentId}/reject-join")
    public ClassMembershipResponse rejectJoinRequest(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.rejectJoinRequest(id, studentId, request);
    }
}

