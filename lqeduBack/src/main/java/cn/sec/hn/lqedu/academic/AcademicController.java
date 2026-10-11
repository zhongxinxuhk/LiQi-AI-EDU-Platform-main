package cn.sec.hn.lqedu.academic;

import cn.sec.hn.lqedu.auth.ActorUserId;
import cn.sec.hn.lqedu.auth.AuthorizationService;
import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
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
    private final AuthorizationService authorizationService;

    public AcademicController(AcademicService service, AuthorizationService authorizationService) {
        this.service = service;
        this.authorizationService = authorizationService;
    }

    @GetMapping("/classes")
    @RequireAnyRole("admin")
    public ClassPageResponse listClasses(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.listClasses(q, status, page, pageSize);
    }

    @PostMapping("/classes")
    @RequireAnyRole("admin")
    public ClassResponse createClass(@RequestBody ClassUpsertRequest request) {
        return service.createClass(request);
    }

    @GetMapping("/classes/{id}")
    @RequireAnyRole("admin")
    public ClassResponse getClass(@PathVariable UUID id) {
        return service.getClass(id);
    }

    @PutMapping("/classes/{id}")
    @RequireAnyRole("admin")
    public ClassResponse updateClass(@PathVariable UUID id, @RequestBody ClassUpsertRequest request) {
        return service.updateClass(id, request);
    }

    @PostMapping("/classes/{id}/archive")
    @RequireAnyRole("admin")
    public ClassResponse archiveClass(@PathVariable UUID id) {
        return service.archiveClass(id);
    }

    @PostMapping("/classes/{id}/students")
    @RequireAnyRole("admin")
    public ClassResponse addStudents(@PathVariable UUID id, @RequestBody ClassMembersUpdateRequest request) {
        return service.inviteStudents(id, request);
    }

    @PostMapping("/classes/{id}/students/invitations")
    @RequireAnyRole("teacher")
    public ClassResponse inviteStudents(@PathVariable UUID id, @RequestBody ClassMembersUpdateRequest request) {
        return service.inviteStudents(id, request);
    }

    @DeleteMapping("/classes/{id}/students/{userId}")
    @RequireAnyRole("admin")
    public ClassResponse removeStudent(@PathVariable UUID id, @PathVariable UUID userId) {
        return service.removeStudent(id, userId);
    }

    @PostMapping("/classes/{id}/teachers")
    @RequireAnyRole("admin")
    public ClassResponse addTeachers(@PathVariable UUID id, @RequestBody ClassMembersUpdateRequest request) {
        return service.addTeachers(id, request);
    }

    @DeleteMapping("/classes/{id}/teachers/{userId}")
    @RequireAnyRole("admin")
    public ClassResponse removeTeacher(@PathVariable UUID id, @PathVariable UUID userId) {
        return service.removeTeacher(id, userId);
    }

    @GetMapping("/teachers/{teacherId}/classes")
    @RequireSelfOrAdmin("teacherId")
    public List<ClassResponse> listTeacherClasses(@PathVariable UUID teacherId) {
        return service.listTeacherClasses(teacherId);
    }

    @GetMapping("/students/search")
    @RequireAnyRole("teacher")
    public List<StudentSearchResponse> searchStudents(
            @RequestParam(required = false) String q,
            @RequestParam(required = false) UUID classId,
            @RequestParam(defaultValue = "20") int limit
    ) {
        return service.searchStudents(q, classId, limit);
    }

    @PostMapping("/classes/join")
    @RequireAnyRole("student")
    public ClassMembershipResponse joinClassByCode(
            @RequestBody ClassJoinRequest request,
            @ActorUserId UUID actorUserId
    ) {
        // 入参 studentId 必须与登录身份一致；actor 缺失（legacy / 过渡直连）沿用入参（子束 4 删除回退）。
        UUID studentId = authorizationService.bindActorIdentity(actorUserId, request.studentId());
        return service.joinClassByCode(new ClassJoinRequest(studentId, request.joinCode(), request.requestMessage()));
    }

    @PostMapping("/classes/{id}/students/{studentId}/accept-invitation")
    @RequireSelfOrAdmin("studentId")
    public ClassMembershipResponse acceptInvitation(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.acceptInvitation(id, studentId, request);
    }

    @PostMapping("/classes/{id}/students/{studentId}/reject-invitation")
    @RequireSelfOrAdmin("studentId")
    public ClassMembershipResponse rejectInvitation(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.rejectInvitation(id, studentId, request);
    }

    @PostMapping("/classes/{id}/students/{studentId}/approve-join")
    @RequireAnyRole("teacher")
    public ClassMembershipResponse approveJoinRequest(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.approveJoinRequest(id, studentId, request);
    }

    @PostMapping("/classes/{id}/students/{studentId}/reject-join")
    @RequireAnyRole("teacher")
    public ClassMembershipResponse rejectJoinRequest(
            @PathVariable UUID id,
            @PathVariable UUID studentId,
            @RequestBody ClassMembershipActionRequest request
    ) {
        return service.rejectJoinRequest(id, studentId, request);
    }
}

