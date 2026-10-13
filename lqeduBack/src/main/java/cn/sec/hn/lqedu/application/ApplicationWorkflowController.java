package cn.sec.hn.lqedu.application;

import cn.sec.hn.lqedu.auth.ActorUserId;
import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.http.HttpStatus;
import org.springframework.web.bind.annotation.*;

import java.util.UUID;

/** 申请创建与单级审批。用户身份来自已验签令牌，不接受请求体自报身份。 */
@RestController
@RequestMapping("/api/admin")
public class ApplicationWorkflowController {
    private final ApplicationService service;

    public ApplicationWorkflowController(ApplicationService service) {
        this.service = service;
    }

    @PostMapping("/students/{studentId}/applications")
    @RequireSelfOrAdmin("studentId")
    @ResponseStatus(HttpStatus.CREATED)
    public ApplicationDetailResponse create(@PathVariable UUID studentId,
                                            @RequestBody ApplicationCreateRequest request) {
        return service.create(studentId, request);
    }

    @GetMapping("/students/{studentId}/applications/{applicationId}")
    @RequireSelfOrAdmin("studentId")
    public ApplicationDetailResponse detail(@PathVariable UUID studentId, @PathVariable UUID applicationId) {
        return service.studentDetail(studentId, applicationId);
    }

    @GetMapping("/applications")
    @RequireAnyRole("admin")
    public ApplicationPageResponse list(@RequestParam(required = false) String status,
            @RequestParam(defaultValue = "1") int page, @RequestParam(defaultValue = "20") int pageSize) {
        return service.adminList(status, page, pageSize);
    }

    @PostMapping("/applications/{applicationId}/review")
    @RequireAnyRole("admin")
    public ApplicationDetailResponse review(@ActorUserId UUID reviewerId, @PathVariable UUID applicationId,
                                            @RequestBody ApplicationReviewRequest request) {
        return service.review(reviewerId, applicationId, request);
    }
}
