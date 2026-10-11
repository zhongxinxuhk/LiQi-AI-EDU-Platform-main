package cn.sec.hn.lqedu.course;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RequestParam;
import org.springframework.web.bind.annotation.RestController;

/**
 * 课程模板接口（管理端，第 5 期）。
 *
 * <p>路径用 {@code /api/admin/course-templates} 而非挂在 {@code /api/admin/courses}
 * 之下：后者已有 {@code /{id}} 系路径变量，避免 "templates" 与课程 ID 互相误匹配。
 * 鉴权沿用现有约定，由前端 BFF 层统一施加 {@code requireRole("admin")}。
 */
@RestController
@RequestMapping("/api/admin/course-templates")
@RequireAnyRole("admin")
public class CourseTemplateController {
    private final CourseTemplateService service;

    public CourseTemplateController(CourseTemplateService service) {
        this.service = service;
    }

    @GetMapping
    public CourseTemplatePageResponse list(
            @RequestParam(defaultValue = "1") int page,
            @RequestParam(defaultValue = "20") int pageSize
    ) {
        return service.list(page, pageSize);
    }
}
