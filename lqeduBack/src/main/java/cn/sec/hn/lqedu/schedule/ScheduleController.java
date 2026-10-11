package cn.sec.hn.lqedu.schedule;

import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 学生课表接口。
 *
 * <p>路径与仓库其它学生维度接口一致（{@code /api/admin/students/{studentId}/...}），
 * 由前端 BFF 用会话身份填充 {@code studentId}。
 */
@RestController
@RequestMapping("/api/admin")
@RequireSelfOrAdmin("studentId")
public class ScheduleController {

    private final ScheduleService service;

    public ScheduleController(ScheduleService service) {
        this.service = service;
    }

    /**
     * @param week 教学周；不传表示「全部周次」（不做周次窗口过滤）
     */
    @GetMapping("/students/{studentId}/schedule")
    public StudentScheduleResponse studentSchedule(
            @PathVariable UUID studentId,
            @RequestParam(required = false) Integer week) {
        return service.studentSchedule(studentId, week);
    }
}
