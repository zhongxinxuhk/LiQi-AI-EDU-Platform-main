package cn.sec.hn.lqedu.competition;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 学生竞赛接口（第 4 期子束 2）。
 *
 * <p>路径与仓库其它学生维度接口一致（{@code /api/admin/students/{studentId}/...}），
 * 由前端 BFF 用会话身份填充 {@code studentId}，学生之间无法互看报名态信息。
 */
@RestController
@RequestMapping("/api/admin")
@RequireSelfOrAdmin("studentId")
public class CompetitionController {

    private final CompetitionService service;

    public CompetitionController(CompetitionService service) {
        this.service = service;
    }

    @GetMapping("/students/{studentId}/competitions")
    public StudentCompetitionsResponse studentCompetitions(@PathVariable UUID studentId) {
        return service.studentCompetitions(studentId);
    }
}
