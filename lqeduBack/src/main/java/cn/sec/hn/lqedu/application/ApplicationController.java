package cn.sec.hn.lqedu.application;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 学生申请接口（第 4 期子束 3）。
 *
 * <p>路径与仓库其它学生维度接口一致（{@code /api/admin/students/{studentId}/...}），
 * 由前端 BFF 用会话身份填充 {@code studentId}，学生之间无法互看申请。
 */
@RestController
@RequestMapping("/api/admin")
@RequireSelfOrAdmin("studentId")
public class ApplicationController {

    private final ApplicationService service;

    public ApplicationController(ApplicationService service) {
        this.service = service;
    }

    @GetMapping("/students/{studentId}/applications")
    public StudentApplicationsResponse studentApplications(@PathVariable UUID studentId) {
        return service.studentApplications(studentId);
    }
}
