package cn.sec.hn.lqedu.profile;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 学生个人中心接口。
 *
 * <p>路径遵循仓库既有约定：管理端统一挂 {@code /api/admin}，学生维度用
 * {@code students/{studentId}} 前缀（与 {@code .../schedule}、{@code .../preferences} 一致），
 * 由前端 BFF 用会话身份填充 {@code studentId}，前端无法指定他人 ID。
 */
@RestController
@RequestMapping("/api/admin")
@RequireSelfOrAdmin("studentId")
public class ProfileController {

    private final StudentProfileService service;

    public ProfileController(StudentProfileService service) {
        this.service = service;
    }

    /** 个人中心聚合：学业统计 + 逐课程成绩 + 最近学习轨迹。 */
    @GetMapping("/students/{studentId}/profile/summary")
    public StudentProfileSummaryResponse studentProfileSummary(@PathVariable UUID studentId) {
        return service.summary(studentId);
    }
}
