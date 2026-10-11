package cn.sec.hn.lqedu.dashboard;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import cn.sec.hn.lqedu.auth.RequireSelfOrAdmin;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.PathVariable;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

import java.util.UUID;

/**
 * 看板类聚合接口。
 *
 * <p>对应方案文档 §4.1 A 类中「需新增的 2 个聚合接口」：
 * <ul>
 *   <li>{@code GET /api/admin/dashboard/summary}　管理端数据看板（避免前端 N+1）</li>
 *   <li>{@code GET /api/admin/teachers/{teacherId}/dashboard}　教师教学工作台（后续聚合接口的样板）</li>
 * </ul>
 *
 * <p>两个接口均只读、无新表、无迁移。鉴权沿用现有 Basic Auth + 请求头 actor
 * 约定，由前端 BFF 层统一施加管理员 / 教师角色校验。
 */
@RestController
@RequestMapping("/api/admin")
public class DashboardController {

    private final DashboardService service;

    public DashboardController(DashboardService service) {
        this.service = service;
    }

    /** 管理端数据看板聚合。 */
    @GetMapping("/dashboard/summary")
    @RequireAnyRole("admin")
    public AdminDashboardSummaryResponse adminSummary() {
        return service.adminSummary();
    }

    /** 教师教学工作台聚合。 */
    @GetMapping("/teachers/{teacherId}/dashboard")
    @RequireSelfOrAdmin("teacherId")
    public TeacherDashboardSummaryResponse teacherSummary(@PathVariable UUID teacherId) {
        return service.teacherSummary(teacherId);
    }
}
