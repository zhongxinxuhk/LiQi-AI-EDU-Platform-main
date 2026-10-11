package cn.sec.hn.lqedu.resource;

import cn.sec.hn.lqedu.auth.RequireAnyRole;
import org.springframework.web.bind.annotation.GetMapping;
import org.springframework.web.bind.annotation.RequestMapping;
import org.springframework.web.bind.annotation.RestController;

/**
 * 算力接口（管理端，只读，第 7 期子束 1）。
 *
 * <p>鉴权沿用现有约定，由前端 BFF 层统一施加 {@code requireRole("admin")}。
 */
@RestController
@RequestMapping("/api/admin/resources/compute")
@RequireAnyRole("admin")
public class ComputeController {

    private final ComputeService service;

    public ComputeController(ComputeService service) {
        this.service = service;
    }

    @GetMapping
    public ComputeOverviewResponse overview() {
        return service.overview();
    }
}
